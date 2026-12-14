package vn.quanlythuctap.client;

import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoClassRosterStore;
import vn.quanlythuctap.server.model.DemoCourseClassStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.OtpPasswordResetService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import javax.swing.JFrame;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Swing UI integration test for AcademicCatalogWindow, CourseClassWindow, and ClassRosterWindow
 * backed exclusively by UnifiedSocketServer (no HTTP/Tomcat server running).
 */
public final class AcademicWindowsUiSmoke {
    @FunctionalInterface private interface Condition { boolean check() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        DemoCourseClassStore classes = new DemoCourseClassStore(catalog, store);
        DemoClassRosterStore roster = new DemoClassRosterStore(classes, store);
        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("ui-acad-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        var nowRef = new AtomicReference<>(java.time.Instant.parse("2026-12-07T05:00:00Z"));
        java.time.Clock testClock = new java.time.Clock() {
            @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
            @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public java.time.Instant instant() { return nowRef.get(); }
        };
        RequestDispatcher dispatcher = new RequestDispatcher(new InternshipController(store), null, null, sm, monitoring)
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(store, null, null, null, null)
                .withOtpResetService(new OtpPasswordResetService(store, testClock));

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 20, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient socket = new UnifiedSocketClient("127.0.0.1", server.port())) {

            Session pdt = ProtocolEnvelope.mapper().treeToValue(
                    socket.send("LOGIN", "", Map.of("username", "demo_pdt", "password", "Demo@12345")).payload(),
                    Session.class);
            AcademicCatalogApi api = new AcademicCatalogApi(socket);

            JFrame owner = edt(() -> new JFrame("Owner"));
            try {
                // 1. AcademicCatalogWindow (modal JDialog: show via invokeLater so EDT isn't blocked on caller)
                AtomicReference<AcademicCatalogWindow> catRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new AcademicCatalogWindow(owner, api, pdt);
                    catRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> catRef.get() != null && countTableRows(catRef.get()) > 0,
                        "AcademicCatalogWindow did not load rows via Socket");
                edt(() -> { catRef.get().dispose(); return null; });

                // 2. CourseClassWindow
                AtomicReference<CourseClassWindow> ccRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new CourseClassWindow(owner, api, pdt);
                    ccRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> ccRef.get() != null && countTableRows(ccRef.get()) > 0,
                        "CourseClassWindow did not load rows via Socket");

                // 3. ClassRosterWindow (from first class item)
                var classList = api.listCourseClasses(pdt.token(), Map.of());
                if (classList.isEmpty()) throw new AssertionError("Expected at least 1 demo course class");
                AtomicReference<ClassRosterWindow> rosterRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new ClassRosterWindow(ccRef.get(), api, pdt.token(), classList.get(0), true);
                    rosterRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> rosterRef.get() != null && countTableRows(rosterRef.get()) > 0,
                        "ClassRosterWindow did not load enrolled students via Socket");
                edt(() -> {
                    rosterRef.get().dispose();
                    ccRef.get().dispose();
                    return null;
                });

                // 4. AccountManagementWindow + ACCOUNT_CREATE / STUDENT_CREATE via demo_admin
                Session admin = ProtocolEnvelope.mapper().treeToValue(
                        socket.send("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345")).payload(),
                        Session.class);
                api.saveAccount(null, admin.token(), Map.of(
                        "username", "staff_ui_test",
                        "password", "Demo@12345",
                        "fullName", "Nhân viên tạo từ UI",
                        "email", "staff.ui@truong.edu.vn",
                        "role", "NHAN_VIEN_DAO_TAO"
                ));
                Session createdStaff = ProtocolEnvelope.mapper().treeToValue(
                        socket.send("LOGIN", "", Map.of("username", "staff_ui_test", "password", "Demo@12345")).payload(),
                        Session.class);
                if (!"NHAN_VIEN_DAO_TAO".equals(createdStaff.role())) {
                    throw new AssertionError("Created staff account failed login role check.");
                }
                long facultyId = api.list("khoa", admin.token()).get(0).path("id").asLong();
                api.saveStudent(null, admin.token(), Map.of(
                        "username", "sv_ui_test",
                        "password", "Demo@12345",
                        "fullName", "Sinh viên tạo từ UI",
                        "email", "sv.ui@truong.edu.vn",
                        "studentCode", "SV99999",
                        "facultyId", facultyId,
                        "className", "KTPM99",
                        "major", "Kỹ thuật phần mềm",
                        "birthDate", "2004-05-10",
                        "studyStatus", "DANG_HOC"
                ));
                if (api.listStudents(admin.token(), "SV99999", null).size() != 1) {
                    throw new AssertionError("Created student SV99999 not found in STUDENT_LIST.");
                }
                AtomicReference<AccountManagementWindow> accRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new AccountManagementWindow(owner, api, admin);
                    accRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> accRef.get() != null && accRef.get().isVisible(), "AccountManagementWindow did not appear");
                var accWin = accRef.get();
                waitFor(() -> countTableRows(accWin) > 0 && loadedAccountCount(accWin) >= 15,
                        "AccountManagementWindow failed to load accounts");
                edt(() -> { accWin.dispose(); return null; });

                // 5. Forgot Password 6-digit OTP + 60s expiry + reset + ForgotPasswordDialog
                var neutralResp = socket.send("FORGOT_PASSWORD_REQUEST", "",
                        Map.of("username", "demo01", "email", "wrong@example.invalid")).payload();
                if (!neutralResp.path("devOtp").asText("").isEmpty()) {
                    throw new AssertionError("Wrong email must not issue an OTP.");
                }
                nowRef.set(nowRef.get().plusSeconds(31));

                var otpReq1 = socket.send("FORGOT_PASSWORD_REQUEST", "", Map.of(
                        "username", "demo01", "email", "demo01@example.invalid")).payload();
                String otp1 = otpReq1.path("devOtp").asText("");
                if (!otp1.matches("\\d{6}") || otpReq1.path("expiresInSeconds").asInt() != 60) {
                    throw new AssertionError("Expected 6-digit OTP with 60s expiry.");
                }
                nowRef.set(nowRef.get().plusSeconds(61));
                boolean expiredRejected = false;
                try {
                    socket.send("FORGOT_PASSWORD_VERIFY", "", Map.of("username", "demo01", "otp", otp1));
                } catch (vn.quanlythuctap.api.BusinessException expected) {
                    expiredRejected = expected.getMessage().contains("hết hạn");
                }
                if (!expiredRejected) throw new AssertionError("Expired OTP (>60s) should be rejected.");

                var otpReq2 = socket.send("FORGOT_PASSWORD_REQUEST", "", Map.of(
                        "username", "demo01", "email", "demo01@example.invalid")).payload();
                String otp2 = otpReq2.path("devOtp").asText("");
                var verifyRes = socket.send("FORGOT_PASSWORD_VERIFY", "", Map.of("username", "demo01", "otp", otp2)).payload();
                String resetToken = verifyRes.path("resetToken").asText("");
                socket.send("FORGOT_PASSWORD_RESET", "", Map.of(
                        "username", "demo01", "resetToken", resetToken, "newPassword", "NewPass@2026"));

                Session relogin = ProtocolEnvelope.mapper().treeToValue(
                        socket.send("LOGIN", "", Map.of("username", "demo01", "password", "NewPass@2026")).payload(),
                        Session.class);
                if (relogin.accountId() != 1) throw new AssertionError("Relogin with new password failed.");

                AtomicReference<ForgotPasswordDialog> fpRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var d = new ForgotPasswordDialog(owner, "demo01", () -> socket);
                    fpRef.set(d);
                    d.setVisible(true);
                });
                waitFor(() -> fpRef.get() != null && fpRef.get().isVisible(), "ForgotPasswordDialog did not appear");
                edt(() -> { fpRef.get().dispose(); return null; });
            } finally {
                edt(() -> {
                    for (Window w : Window.getWindows()) w.dispose();
                    owner.dispose();
                    return null;
                });
            }
            System.out.println("PASS ACADEMIC WINDOWS UI SMOKE: AcademicCatalogWindow, CourseClassWindow, and ClassRosterWindow loaded via UnifiedSocketClient with zero HTTP server.");
        } finally {
            monitoring.close();
        }
    }

    private static int loadedAccountCount(AccountManagementWindow win) {
        try {
            var f = AccountManagementWindow.class.getDeclaredField("accounts");
            f.setAccessible(true);
            return ((java.util.List<?>) f.get(win)).size();
        } catch (Exception e) {
            return -1;
        }
    }

    private static int countTableRows(Container root) {
        JTable table = findTable(root);
        return table == null ? -1 : table.getRowCount();
    }

    private static JTable findTable(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JTable t) return t;
            if (c instanceof Container child) {
                JTable found = findTable(child);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static <T> T edt(java.util.concurrent.Callable<T> task) throws Exception {
        final Object[] box = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            try { box[0] = task.call(); } catch (Exception e) { throw new RuntimeException(e); }
        });
        @SuppressWarnings("unchecked")
        T res = (T) box[0];
        return res;
    }

    private static void waitFor(Condition cond, String failureMsg) throws Exception {
        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            if (edt(cond::check)) return;
            Thread.sleep(60);
        }
        throw new AssertionError(failureMsg);
    }
}
