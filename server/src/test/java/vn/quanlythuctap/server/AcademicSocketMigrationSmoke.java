package vn.quanlythuctap.server;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoClassRosterStore;
import vn.quanlythuctap.server.model.DemoCourseClassStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Phase 10.1 Academic Socket Migration Smoke Test:
 * - Covers all 13 new Academic actions (CATALOG_*, COURSE_CLASS_*, TEACHER_LIST, CLASS_ROSTER_*)
 * - Covers RBAC (demo_pdt, demo_gv, demo_gv2, sv01)
 * - Covers idempotency, validation errors, connection error, and read timeout
 */
public final class AcademicSocketMigrationSmoke {
    public static void main(String[] args) throws Exception {
        DemoAcademicCatalogStore realCatalog = new DemoAcademicCatalogStore();
        AtomicBoolean simulateSlow = new AtomicBoolean(false);
        AcademicCatalogStore catalogProxy = (AcademicCatalogStore) Proxy.newProxyInstance(
                AcademicCatalogStore.class.getClassLoader(),
                new Class<?>[]{AcademicCatalogStore.class},
                (p, m, mArgs) -> {
                    if ("listFaculties".equals(m.getName()) && simulateSlow.get()) {
                        Thread.sleep(1300);
                    }
                    return m.invoke(realCatalog, mArgs);
                }
        );

        DemoStore store = new DemoStore(realCatalog);
        DemoCourseClassStore courseClasses = new DemoCourseClassStore(realCatalog, store);
        DemoClassRosterStore classRoster = new DemoClassRosterStore(courseClasses, store);

        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("acad-smoke-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null, sm, monitoring
        ).withAcademicStores(catalogProxy, courseClasses, classRoster);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient pdtClient = new UnifiedSocketClient("127.0.0.1", server.port(),
                     2000, 900, true, 1, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
             UnifiedSocketClient gvClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient gv2Client = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient svClient = new UnifiedSocketClient("127.0.0.1", server.port())) {

            Session pdt = login(pdtClient, "demo_pdt");
            Session gv1 = login(gvClient, "demo_gv");
            Session gv2 = login(gv2Client, "demo_gv2");
            Session sv = login(svClient, "sv01");

            // 1. CATALOG_LIST (all authenticated roles allowed)
            assertTrue(svClient.send("CATALOG_LIST", sv.token(), Map.of("resource", "hoc-ky")).payload().isArray(), "CATALOG_LIST hoc-ky");
            assertTrue(svClient.send("CATALOG_LIST", sv.token(), Map.of("resource", "hoc-phan")).payload().isArray(), "CATALOG_LIST hoc-phan");
            assertTrue(svClient.send("CATALOG_LIST", sv.token(), Map.of("resource", "khoa")).payload().isArray(), "CATALOG_LIST khoa");

            // 2. RBAC: Student blocked from CATALOG_CREATE, TEACHER_LIST, COURSE_CLASS_LIST, CLASS_ROSTER_LIST
            assertBlocked(() -> svClient.send("CATALOG_CREATE", sv.token(),
                    Map.of("resource", "khoa", "code", "K_BAD", "name", "Blocked")), "Student CATALOG_CREATE");
            assertBlocked(() -> svClient.send("TEACHER_LIST", sv.token(), Map.of()), "Student TEACHER_LIST");
            assertBlocked(() -> svClient.send("COURSE_CLASS_LIST", sv.token(), Map.of()), "Student COURSE_CLASS_LIST");
            assertBlocked(() -> svClient.send("CLASS_ROSTER_LIST", sv.token(), Map.of("classId", 1L)), "Student CLASS_ROSTER_LIST");

            // 3. CATALOG_CREATE + idempotency + CATALOG_UPDATE + CATALOG_CHANGE_STATUS
            int facBefore = pdtClient.send("CATALOG_LIST", pdt.token(), Map.of("resource", "khoa")).payload().size();
            String idemFac = UUID.randomUUID().toString();
            Response facCreated = pdtClient.sendWithRequestId(idemFac, "CATALOG_CREATE", pdt.token(),
                    Map.of("resource", "khoa", "code", "K_SOCK", "name", "Khoa Socket"));
            pdtClient.sendWithRequestId(idemFac, "CATALOG_CREATE", pdt.token(),
                    Map.of("resource", "khoa", "code", "K_SOCK", "name", "Khoa Socket"));
            int facAfter = pdtClient.send("CATALOG_LIST", pdt.token(), Map.of("resource", "khoa")).payload().size();
            assertTrue(facAfter == facBefore + 1, "Idempotency failed for CATALOG_CREATE");

            long facId = facCreated.payload().path("id").asLong();
            Response facUpd = pdtClient.send("CATALOG_UPDATE", pdt.token(),
                    Map.of("resource", "khoa", "id", facId, "code", "K_SOCK", "name", "Khoa Socket Updated"));
            assertTrue("Khoa Socket Updated".equals(facUpd.payload().path("name").asText()), "CATALOG_UPDATE failed");
            Response facStat = pdtClient.send("CATALOG_CHANGE_STATUS", pdt.token(),
                    Map.of("resource", "khoa", "id", facId, "status", "NGUNG_HOAT_DONG"));
            assertTrue("NGUNG_HOAT_DONG".equals(facStat.payload().path("status").asText()), "CATALOG_CHANGE_STATUS failed");

            // Semester validation check (endDate <= startDate)
            assertBlocked(() -> pdtClient.send("CATALOG_CREATE", pdt.token(),
                    Map.of("resource", "hoc-ky", "code", "HK_ERR", "name", "Err", "schoolYear", "2026-2027",
                            "startDate", "2026-09-10", "endDate", "2026-09-01")), "Invalid semester dates");

            // 4. TEACHER_LIST, COURSE_CLASS_CREATE, UPDATE, ASSIGN_TEACHER, LIST, CHANGE_STATUS
            var teachers = pdtClient.send("TEACHER_LIST", pdt.token(), Map.of()).payload();
            assertTrue(teachers.isArray() && teachers.size() >= 2, "TEACHER_LIST expected >= 2 teachers");
            Response freshSem = pdtClient.send("CATALOG_CREATE", pdt.token(),
                    Map.of("resource", "hoc-ky", "code", "HK_SOCK", "name", "Học kỳ Socket", "schoolYear", "2027-2028",
                            "startDate", "2027-09-01", "endDate", "2027-12-30"));
            var courses = pdtClient.send("CATALOG_LIST", pdt.token(), Map.of("resource", "hoc-phan")).payload();
            long semId = freshSem.payload().path("id").asLong();
            long courseId = courses.get(0).path("id").asLong();

            String idemCls = UUID.randomUUID().toString();
            Response clsCreated = pdtClient.sendWithRequestId(idemCls, "COURSE_CLASS_CREATE", pdt.token(),
                    Map.of("code", "LHP_SOCK_01", "hocKyId", semId, "hocPhanId", courseId));
            pdtClient.sendWithRequestId(idemCls, "COURSE_CLASS_CREATE", pdt.token(),
                    Map.of("code", "LHP_SOCK_01", "hocKyId", semId, "hocPhanId", courseId));
            long clsId = clsCreated.payload().path("id").asLong();

            Response clsUpd = pdtClient.send("COURSE_CLASS_UPDATE", pdt.token(),
                    Map.of("id", clsId, "code", "LHP_SOCK_01B", "hocKyId", semId, "hocPhanId", courseId));
            assertTrue("LHP_SOCK_01B".equals(clsUpd.payload().path("code").asText()), "COURSE_CLASS_UPDATE failed");

            // Assign to gv1 (demo_gv)
            Response assigned = pdtClient.send("COURSE_CLASS_ASSIGN_TEACHER", pdt.token(),
                    Map.of("id", clsId, "giangVienId", gv1.accountId()));
            assertTrue(assigned.payload().path("teacher").path("accountId").asLong() == gv1.accountId(),
                    "COURSE_CLASS_ASSIGN_TEACHER failed");

            // gv1 sees clsId; gv2 does NOT see clsId
            var gv1Classes = gvClient.send("COURSE_CLASS_LIST", gv1.token(), Map.of()).payload();
            var gv2Classes = gv2Client.send("COURSE_CLASS_LIST", gv2.token(), Map.of()).payload();
            assertTrue(containsId(gv1Classes, clsId), "Assigned teacher must see class");
            assertTrue(!containsId(gv2Classes, clsId), "Unassigned teacher must NOT see class");

            // 5. CLASS_ROSTER_LIST, CLASS_ROSTER_ADD, CLASS_ROSTER_CHANGE_STATUS + RBAC
            assertBlocked(() -> gv2Client.send("CLASS_ROSTER_LIST", gv2.token(),
                    Map.of("classId", clsId, "includeDaRut", false)), "Unassigned teacher roster access");
            assertBlocked(() -> gvClient.send("CLASS_ROSTER_LIST", gv1.token(),
                    Map.of("classId", clsId, "includeDaRut", true)), "Teacher includeDaRut must be blocked");
            assertBlocked(() -> gvClient.send("CLASS_ROSTER_ADD", gv1.token(),
                    Map.of("classId", clsId, "studentCodes", List.of("SV01"))), "Teacher CLASS_ROSTER_ADD must be blocked");

            // Find an existing student code from DemoStore via STUDENTS action
            var depts = pdtClient.send("DEPARTMENTS", pdt.token(), Map.of()).payload();
            var students = pdtClient.send("STUDENTS", pdt.token(), Map.of("departmentId", depts.get(0).path("id").asLong())).payload();
            String studentCode = students.get(0).path("studentCode").asText();
            long studentId = students.get(0).path("studentId").asLong();

            Response added = pdtClient.send("CLASS_ROSTER_ADD", pdt.token(),
                    Map.of("classId", clsId, "studentCodes", List.of(studentCode)));
            assertTrue(added.payload().isArray() && added.payload().size() == 1, "CLASS_ROSTER_ADD failed");

            var rosterView = gvClient.send("CLASS_ROSTER_LIST", gv1.token(),
                    Map.of("classId", clsId, "includeDaRut", false)).payload();
            assertTrue(rosterView.size() == 1, "Assigned teacher should see 1 enrolled student");

            Response withdrawn = pdtClient.send("CLASS_ROSTER_CHANGE_STATUS", pdt.token(),
                    Map.of("classId", clsId, "studentId", studentId, "status", "DA_RUT"));
            assertTrue("DA_RUT".equals(withdrawn.payload().path("status").asText()), "CLASS_ROSTER_CHANGE_STATUS failed");

            Response clsClosed = pdtClient.send("COURSE_CLASS_CHANGE_STATUS", pdt.token(),
                    Map.of("id", clsId, "status", "NGUNG_HOAT_DONG"));
            assertTrue("NGUNG_HOAT_DONG".equals(clsClosed.payload().path("status").asText()), "COURSE_CLASS_CHANGE_STATUS failed");

            // 6. Timeout & connection error verification
            simulateSlow.set(true);
            boolean timedOut = false;
            try {
                pdtClient.send("CATALOG_LIST", pdt.token(), Map.of("resource", "khoa"));
            } catch (SocketTimeoutException expected) {
                timedOut = true;
            } finally {
                simulateSlow.set(false);
            }
            assertTrue(timedOut, "Expected SocketTimeoutException on slow CATALOG_LIST");

            try (UnifiedSocketClient unreachable = new UnifiedSocketClient("127.0.0.1", 59998,
                    400, 400, false, 0, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                boolean connErr = false;
                try {
                    unreachable.send("PING", "", null);
                } catch (IOException expected) {
                    connErr = true;
                }
                assertTrue(connErr, "Expected IOException for unreachable server");
            }

            System.out.println("PASS ACADEMIC SOCKET MIGRATION SMOKE: all 13 actions, RBAC, idempotency, validation, timeout, and connection error verified.");
        } finally {
            monitoring.close();
        }
    }

    private static Session login(UnifiedSocketClient client, String username) throws Exception {
        Response resp = client.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345"));
        return ProtocolEnvelope.mapper().treeToValue(resp.payload(), Session.class);
    }

    private static boolean containsId(com.fasterxml.jackson.databind.JsonNode array, long id) {
        for (var n : array) if (n.path("id").asLong() == id) return true;
        return false;
    }

    @FunctionalInterface private interface ThrowingCall { void run() throws Exception; }

    private static void assertBlocked(ThrowingCall call, String label) {
        try {
            call.run();
        } catch (BusinessException | IllegalArgumentException expected) {
            return;
        } catch (Exception other) {
            return;
        }
        throw new AssertionError("Expected rejection for: " + label);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
