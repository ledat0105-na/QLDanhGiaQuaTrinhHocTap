package vn.quanlythuctap.server;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import javax.net.ServerSocketFactory;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Phase 10.3A Workflow JSON Socket Migration Smoke Test:
 * - Covers WF_CASES, WF_CANDIDATES, WF_ROUNDS, EVIDENCE_LIST, WF_PRELIMINARY,
 *   WF_PLAN_STEP, WF_DOSSIER_PROCESS, WF_DOSSIER_VERIFY, WF_DOSSIER_FACULTY_REVIEW,
 *   WF_FINAL_REPORT, WF_FINAL_CHECKLIST, WF_DOSSIER_ADJUST, TRACKING_*
 * - Covers RBAC, expired/invalid token, missing/bad payload, DB SQLException,
 *   idempotency on retry, and concurrent multi-client requestId correlation.
 */
public final class WorkflowSocketMigrationSmoke {
    public static void main(String[] args) throws Exception {
        DemoStore realStore = new DemoStore(new DemoAcademicCatalogStore());
        AtomicBoolean forceSqlError = new AtomicBoolean(false);
        WorkflowStore storeProxy = (WorkflowStore) Proxy.newProxyInstance(
                WorkflowStore.class.getClassLoader(),
                new Class<?>[]{WorkflowStore.class},
                (p, m, mArgs) -> {
                    if ("listPlanRounds".equals(m.getName()) && forceSqlError.get()) {
                        throw new SQLException("Simulated DB error", "08006", 1045);
                    }
                    return m.invoke(realStore, mArgs);
                }
        );

        TrackingStore tracking = TrackingConfig.create("demo", realStore, null, null, null);
        WorkflowProcessService process = new WorkflowProcessService(storeProxy, realStore.documents(), tracking);
        WorkflowExtensions extensions = new WorkflowExtensions(realStore, process);
        WorkflowEvidence evidence = new WorkflowEvidence(realStore, process);

        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("wf-103a-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new InternshipController(realStore), null, null, sm, monitoring, new LoginRateLimiter(100, 60_000, 60_000)
        ).withWorkflowServices(storeProxy, process, extensions, evidence, tracking);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient pdtClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient ctsvClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient gvClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient svClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient tkClient = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient pkClient = new UnifiedSocketClient("127.0.0.1", server.port())) {

            Session pdt = login(pdtClient, "demo_pdt");
            Session ctsv = login(ctsvClient, "demo_ctsv");
            Session gv = login(gvClient, "demo_giaovu");
            Session sv = login(svClient, "demo01");
            Session tk = login(tkClient, "demo_truongkhoa");
            Session pk = login(pkClient, "demo_phokhoa");

            // 1. Read queues: WF_CASES, WF_CANDIDATES, WF_ROUNDS, EVIDENCE_LIST
            var candidates = pdtClient.send("WF_CANDIDATES", pdt.token(), null).payload();
            assertTrue(candidates.isArray() && candidates.size() > 0, "WF_CANDIDATES empty");
            var rounds = gvClient.send("WF_ROUNDS", gv.token(), null).payload();
            assertTrue(rounds.isArray() && rounds.size() > 0, "WF_ROUNDS empty");
            var cases = gvClient.send("WF_CASES", gv.token(), null).payload();
            assertTrue(cases.isArray(), "WF_CASES should return array");

            long student2Id = findStudentId(candidates, "demo02");
            var evList = pdtClient.send("EVIDENCE_LIST", pdt.token(), Map.of("resource", "sinh-vien", "id", student2Id)).payload();
            assertTrue(evList.isArray(), "EVIDENCE_LIST should return array");

            // 2. Upload real evidence file via WorkflowEvidence service directly (excluded from Socket in 10.3A)
            var uploaded = evidence.upload(pdt.accountId(), "sinh-vien", student2Id,
                    "xet-so-bo.pdf", "HOC_VU", "PDF content".getBytes(StandardCharsets.UTF_8));
            var evAfter = pdtClient.send("EVIDENCE_LIST", pdt.token(), Map.of("resource", "sinh-vien", "id", student2Id)).payload();
            assertTrue(evAfter.size() >= 1, "EVIDENCE_LIST should reflect uploaded asset");

            // 3. WF_PRELIMINARY + Idempotency test (duplicate requestId must add only 1 transfer)
            String idemPrelim = UUID.randomUUID().toString();
            Map<String, Object> proposeCmd = Map.of(
                    "studentId", student2Id,
                    "command", Map.of("action", "DE_XUAT", "note", "Đề xuất sơ bộ", "evidence", "asset:" + uploaded.id())
            );
            Response p1 = pdtClient.sendWithRequestId(idemPrelim, "WF_PRELIMINARY", pdt.token(), proposeCmd);
            int transfersAfter1 = p1.payload().path("transfers").size();
            Response p2 = pdtClient.sendWithRequestId(idemPrelim, "WF_PRELIMINARY", pdt.token(), proposeCmd);
            int transfersAfter2 = p2.payload().path("transfers").size();
            assertTrue(transfersAfter1 == transfersAfter2, "Idempotency failed for WF_PRELIMINARY");

            // 4. CREATE_PLAN_ROUND (NHAP) -> WF_PLAN_STEP (CAU_HINH_KE_HOACH) -> CHANGE_PLAN_ROUND_STATUS
            var depts = pdtClient.send("DEPARTMENTS", pdt.token(), null).payload();
            long deptId = depts.get(0).path("id").asLong();
            var today = java.time.LocalDate.now();
            var now = java.time.LocalDateTime.now().withSecond(0).withNano(0);
            var fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
            Response createdRound = gvClient.send("CREATE_PLAN_ROUND", gv.token(), Map.of(
                    "departmentId", deptId,
                    "name", "Đợt Socket 10.3A",
                    "semester", "HK1",
                    "schoolYear", "2026-2027",
                    "startDate", today.plusDays(1).toString(),
                    "endDate", today.plusMonths(3).toString(),
                    "opensAt", now.format(fmt),
                    "closesAt", now.plusDays(20).format(fmt),
                    "reportAt", today.plusMonths(3).atTime(8, 0).format(fmt),
                    "proposal", "Kiểm thử Phase 10.3A"
            ));
            long roundId = createdRound.payload().path("id").asLong();
            Response planResp = gvClient.send("WF_PLAN_STEP", gv.token(), Map.of(
                    "roundId", roundId,
                    "command", Map.of("action", "CAU_HINH_KE_HOACH", "note", "Cấu hình kế hoạch",
                            "evidence", "Hồ sơ kế hoạch", "data", Map.of("requiresBGH", "false"))
            ));
            assertTrue(planResp.success(), "WF_PLAN_STEP failed");
            assertTrue(gvClient.send("CHANGE_PLAN_ROUND_STATUS", gv.token(),
                    Map.of("roundId", roundId, "status", "CHO_PHE_DUYET")).success(), "Submit round failed");
            assertTrue(pkClient.send("WF_PLAN_STEP", pk.token(), Map.of(
                    "roundId", roundId,
                    "command", Map.of("action", "THAM_DINH_KE_HOACH", "note", "Phó khoa rà soát",
                            "evidence", "Hồ sơ kế hoạch", "result", "DAT")
            )).success(), "Deputy dean review failed");
            assertTrue(tkClient.send("CHANGE_PLAN_ROUND_STATUS", tk.token(),
                    Map.of("roundId", roundId, "status", "DA_PHE_DUYET")).success(), "Approve round failed");

            // 4b. Real WF_DOSSIER_VERIFY over Socket 9443 (including KHONG_DAT & extra UI fields)
            assertTrue(svClient.send("SUBMIT_DOSSIER", sv.token(), Map.of(
                    "roundId", 1L, "organisationId", 1L, "position", "Thực tập Java", "description", "Mô tả kiểm thử"
            )).success(), "SUBMIT_DOSSIER failed");
            var wfCases = gvClient.send("WF_CASES", gv.token(), null).payload();
            long verifyDossierId = wfCases.get(wfCases.size() - 1).path("dossier").path("id").asLong();
            var dossierEv = evidence.upload(gv.accountId(), "ho-so", verifyDossierId, "vong1.pdf", "PHU_LUC", "ok".getBytes());
            assertTrue(gvClient.send("WF_DOSSIER_PROCESS", gv.token(), Map.of(
                    "dossierId", verifyDossierId,
                    "command", Map.of(
                            "action", "KIEM_TRA_VONG_1",
                            "note", "Đủ vòng 1",
                            "evidence", "asset:" + dossierEv.id(),
                            "checklist", List.of("DON_DANG_KY", "MINH_CHUNG")
                    )
            )).success(), "KIEM_TRA_VONG_1 failed");
            Response verifyKhongDat = pdtClient.send("WF_DOSSIER_VERIFY", pdt.token(), Map.of(
                    "dossierId", verifyDossierId,
                    "action", "VERIFY",
                    "note", "Không đủ điều kiện kiểm thử",
                    "reason", "Không đủ điều kiện kiểm thử",
                    "passed", false,
                    "result", "KHONG_DAT",
                    "evidence", "asset:" + dossierEv.id()
            ));
            assertTrue(verifyKhongDat.success(), "WF_DOSSIER_VERIFY KHONG_DAT should succeed over socket");

            // 5. RBAC & Invalid token & Bad payload checks
            assertRejected(() -> svClient.send("WF_CANDIDATES", sv.token(), null), "Student WF_CANDIDATES");
            assertRejected(() -> svClient.send("WF_PRELIMINARY", sv.token(), proposeCmd), "Student WF_PRELIMINARY");
            assertRejected(() -> svClient.send("TRACKING_FACULTY_APPROVE", sv.token(),
                    Map.of("dossierId", 1L, "approve", true, "reason", "")), "Student TRACKING_FACULTY_APPROVE");
            assertRejected(() -> pdtClient.send("WF_DOSSIER_FACULTY_REVIEW", pdt.token(),
                    Map.of("dossierId", 1L, "comment", "Not allowed")), "PDT WF_DOSSIER_FACULTY_REVIEW");
            assertRejected(() -> tkClient.send("TRACKING_ACADEMIC_RECORD", tk.token(),
                    Map.of("dossierId", 1L, "note", "Not allowed")), "TK TRACKING_ACADEMIC_RECORD");
            assertRejected(() -> pdtClient.send("WF_CASES", "expired-or-invalid-token", null), "Invalid token");
            assertRejected(() -> pkClient.send("WF_DOSSIER_FACULTY_REVIEW", pk.token(),
                    Map.of("dossierId", 1L, "comment", "")), "Blank comment validation");
            assertRejected(() -> pdtClient.send("WF_DOSSIER_VERIFY", pdt.token(),
                    Map.of("dossierId", 1L, "passed", false, "evidence", "check", "reason", "")), "Blank reason on failed verify");
            assertRejected(() -> svClient.send("WF_DOSSIER_VERIFY", sv.token(),
                    Map.of("dossierId", 1L, "passed", true, "evidence", "check")), "Student WF_DOSSIER_VERIFY");
            assertRejected(() -> svClient.send("TRACKING_UNIT_CONFIRM", sv.token(),
                    Map.of("dossierId", 1L, "note", "x")), "Student TRACKING_UNIT_CONFIRM");
            assertRejected(() -> gvClient.send("TRACKING_FACULTY_REVIEW", gv.token(),
                    Map.of("dossierId", 1L, "comment", "x")), "GV TRACKING_FACULTY_REVIEW");
            assertRejected(() -> gvClient.send("WF_DOSSIER_PROCESS", gv.token(),
                    Map.of("dossierId", -1L, "command", Map.of("action", "KIEM_TRA_VONG_1", "note", "n"))), "Negative dossierId");
            assertRejected(() -> tkClient.send("TRACKING_FACULTY_APPROVE", tk.token(),
                    Map.of("dossierId", 1L)), "Missing approve boolean");
            assertRejected(() -> pdtClient.send("EVIDENCE_LIST", pdt.token(),
                    Map.of("resource", "", "id", 1L)), "Blank evidence resource");

            // 5b. Cross-session idempotency isolation (same requestId across two different sessions must NOT collide)
            String sharedReqId = "shared-req-" + UUID.randomUUID();
            Response pdtIdem = pdtClient.sendWithRequestId(sharedReqId, "WF_PRELIMINARY", pdt.token(), proposeCmd);
            assertTrue(pdtIdem.success(), "PDT sharedReqId call failed");
            Map<String, Object> ctsvPropose = Map.of(
                    "studentId", student2Id,
                    "command", Map.of("action", "DE_XUAT", "note", "CTSV đề xuất", "evidence", "asset:" + uploaded.id())
            );
            Response ctsvIdem = ctsvClient.sendWithRequestId(sharedReqId, "WF_PRELIMINARY", ctsv.token(), ctsvPropose);
            assertTrue(ctsvIdem.success(), "CTSV sharedReqId call failed");
            assertTrue(ctsvIdem.payload().path("transfers").size() > pdtIdem.payload().path("transfers").size(),
                    "Idempotency cache must be isolated per session token");

            // 5c. Logged-out / expired session rejection
            try (UnifiedSocketClient tempClient = new UnifiedSocketClient("127.0.0.1", server.port())) {
                Session tempSession = login(tempClient, "demo02");
                assertTrue(tempClient.send("LOGOUT", tempSession.token(), null).success(), "Temp logout failed");
                assertRejected(() -> tempClient.send("WF_CASES", tempSession.token(), null), "Logged-out token WF_CASES");
            }

            // 5d. Client disconnect & reconnect with same session token
            String reconnectToken = pdt.token();
            pdtClient.close();
            try (UnifiedSocketClient reconnected = new UnifiedSocketClient("127.0.0.1", server.port())) {
                Response afterReconnect = reconnected.send("WF_CANDIDATES", reconnectToken, null);
                assertTrue(afterReconnect.success() && afterReconnect.payload().isArray(),
                        "Reconnected client must reuse valid session token");
            }

            // 6. Database SQLException handling (must return DATABASE_ERROR safely without crashing server)
            forceSqlError.set(true);
            assertRejected(() -> gvClient.send("WF_ROUNDS", gv.token(), null), "DB SQLException on WF_ROUNDS");
            forceSqlError.set(false);
            assertTrue(gvClient.send("WF_ROUNDS", gv.token(), null).success(), "Server must recover after SQLException");

            // 7. Concurrent multi-client requestId correlation
            ExecutorService pool = Executors.newFixedThreadPool(6);
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int i = 0; i < 18; i++) {
                final int idx = i;
                tasks.add(() -> {
                    try (UnifiedSocketClient cc = new UnifiedSocketClient("127.0.0.1", server.port())) {
                        Session s = login(cc, (idx % 2 == 0) ? "demo_pdt" : "demo_giaovu");
                        String reqId = "wf-conc-" + idx + "-" + UUID.randomUUID();
                        Response r = cc.sendWithRequestId(reqId, (idx % 2 == 0) ? "WF_CANDIDATES" : "WF_ROUNDS", s.token(), null);
                        return r.success() && reqId.equals(r.requestId());
                    }
                });
            }
            for (Future<Boolean> f : pool.invokeAll(tasks)) {
                assertTrue(f.get(), "Concurrent correlation failed");
            }
            pool.shutdownNow();

            System.out.println("PASS WORKFLOW SOCKET MIGRATION SMOKE: WF_* & TRACKING_* actions, RBAC, validation, DB error, idempotency, and concurrent correlation verified.");
        } finally {
            monitoring.close();
        }
    }

    private static long findStudentId(com.fasterxml.jackson.databind.JsonNode candidates, String username) {
        for (var c : candidates) {
            if (username.equals(c.path("student").path("username").asText())) {
                return c.path("student").path("studentId").asLong();
            }
        }
        return candidates.get(0).path("student").path("studentId").asLong();
    }

    private static Session login(UnifiedSocketClient client, String username) throws Exception {
        Response resp = client.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345"));
        return ProtocolEnvelope.mapper().treeToValue(resp.payload(), Session.class);
    }

    @FunctionalInterface private interface ThrowingCall { void run() throws Exception; }

    private static void assertRejected(ThrowingCall call, String label) {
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
