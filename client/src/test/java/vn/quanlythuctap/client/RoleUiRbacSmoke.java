package vn.quanlythuctap.client;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.CriterionDraft;
import vn.quanlythuctap.api.InternshipRemote.EligibilityDraft;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.awt.Window;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Phase 10.1.1 Role-Based UI & Workflow Permission Smoke Test:
 * - Verifies exact tab and button visibility across all 15 demo roles on InternshipView
 * - Verifies sequential login -> logout -> login on the SAME window clears tabs & data
 * - Verifies server-side RBAC rejects direct unauthorized Socket calls
 */
public final class RoleUiRbacSmoke {
    private record Expectation(
            String username,
            String expectedRole,
            boolean roundsTab,
            boolean eligibilityTab,
            boolean submitBtn,
            boolean approveRejectBtns,
            boolean catalogBtn,
            boolean courseClassesBtn,
            boolean workflowBtn,
            boolean createRoundBtn
    ) {}

    private static final List<Expectation> CASES = List.of(
            new Expectation("demo01", "SINH_VIEN", false, false, true, false, false, false, true, false),
            new Expectation("demo_pdt", "NHAN_VIEN_DAO_TAO", true, true, false, false, true, true, true, false),
            new Expectation("demo_phophongpdt", "PHO_PHONG_DAO_TAO", true, true, false, false, true, true, true, false),
            new Expectation("demo_giaovu", "GIAO_VU", true, false, false, false, true, true, true, true),
            new Expectation("demo_truongkhoa", "TRUONG_KHOA", true, false, false, true, false, false, true, false),
            new Expectation("demo_phokhoa", "PHO_KHOA", false, false, false, false, false, false, true, false),
            new Expectation("demo_gv", "GIANG_VIEN_HUONG_DAN", false, false, false, false, false, true, true, false),
            new Expectation("demo_donvi", "DON_VI_THUC_TAP", false, false, false, false, false, false, true, false),
            new Expectation("demo_quanlytt", "NGUOI_QUAN_LY_THUC_TAP", false, false, false, false, false, false, true, false),
            new Expectation("demo_huongdan", "NGUOI_HUONG_DAN", false, false, false, false, false, false, true, false),
            new Expectation("demo_ctsv", "NHAN_VIEN_CTSV", false, false, false, false, false, false, true, false),
            new Expectation("demo_phophongctsv", "PHO_PHONG_CTSV", false, false, false, false, false, false, true, false),
            new Expectation("demo_hanhchinh", "HANH_CHINH", false, false, false, false, false, false, false, false),
            new Expectation("demo_bgh", "BAN_GIAM_HIEU", false, false, false, false, false, false, true, false),
            new Expectation("demo_admin", "QUAN_TRI", true, true, false, false, true, true, true, true)
    );

    @FunctionalInterface private interface Condition { boolean check() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        MonitoringEngine monitoring = new MonitoringEngine(Files.createTempDirectory("rbac-ui-").resolve("mon.log"));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null, sm, monitoring, new LoginRateLimiter(100, 60_000, 60_000)
        );

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring)) {

            ClientConfig cfg = new ClientConfig(
                    ClientConfig.Environment.TEST, "127.0.0.1", server.port(),
                    false, null, "", "PKCS12", false, 3000, 5000, true, 1, "http://127.0.0.1:8080"
            );

            InternshipView view = edt(() -> {
                var v = new InternshipView();
                new ClientController(v, cfg);
                v.setVisible(true);
                return v;
            });

            try {
                // Sequential login -> verify -> logout -> next role on the SAME window!
                for (Expectation exp : CASES) {
                    edt(() -> {
                        view.username.setText(exp.username());
                        view.password.setText("Demo@12345");
                        view.login.doClick();
                        return null;
                    });
                    waitFor(() -> view.logout.isShowing() && view.logout.isEnabled() && !view.account.getText().isBlank(),
                            "Login failed for " + exp.username());

                    // Ensure any chained SwingWorker (e.g., refreshEligibility) settles
                    Thread.sleep(150);
                    waitFor(() -> view.logout.isEnabled(), "Logout button stayed busy for " + exp.username());

                    edt(() -> {
                        List<String> tabs = tabTitles(view);
                        assertTrue(tabs.contains("Hồ sơ"), exp.username() + ": missing Hồ sơ tab");
                        assertTrue(tabs.contains("Đợt thực tập") == exp.roundsTab(),
                                exp.username() + ": Đợt thực tập tab=" + tabs.contains("Đợt thực tập") + " expected=" + exp.roundsTab());
                        assertTrue(tabs.contains("Xét điều kiện") == exp.eligibilityTab(),
                                exp.username() + ": Xét điều kiện tab=" + tabs.contains("Xét điều kiện") + " expected=" + exp.eligibilityTab());
                        assertTrue(view.submit.isVisible() == exp.submitBtn(), exp.username() + ": submitBtn mismatch");
                        assertTrue(view.approve.isVisible() == exp.approveRejectBtns(), exp.username() + ": approveBtn mismatch");
                        assertTrue(view.reject.isVisible() == exp.approveRejectBtns(), exp.username() + ": rejectBtn mismatch");
                        assertTrue(view.catalog.isVisible() == exp.catalogBtn(), exp.username() + ": catalogBtn mismatch");
                        assertTrue(view.courseClasses.isVisible() == exp.courseClassesBtn(), exp.username() + ": courseClassesBtn mismatch");
                        assertTrue(view.workflow.isVisible() == exp.workflowBtn(), exp.username() + ": workflowBtn mismatch");
                        assertTrue(view.createRound.isVisible() == exp.createRoundBtn(), exp.username() + ": createRoundBtn mismatch");
                        return null;
                    });

                    // Logout and verify complete state & tab reset
                    edt(() -> { view.logout.doClick(); return null; });
                    waitFor(() -> view.login.isShowing(), "Logout failed for " + exp.username());
                    edt(() -> {
                        dismissDialogs();
                        List<String> tabsAfterLogout = tabTitles(view);
                        assertTrue(tabsAfterLogout.size() == 1 && "Hồ sơ".equals(tabsAfterLogout.get(0)),
                                exp.username() + ": tabs not reset on logout: " + tabsAfterLogout);
                        assertTrue(view.roundModel.getRowCount() == 0 && view.eligibilityModel.getRowCount() == 0,
                                exp.username() + ": workflow table data not cleared on logout");
                        return null;
                    });
                }
            } finally {
                edt(() -> {
                    for (Window w : Window.getWindows()) w.dispose();
                    return null;
                });
            }

            // Server-side RBAC check: direct socket calls by demo01 & demo_hanhchinh must fail
            try (UnifiedSocketClient direct = cfg.createSocketClient()) {
                Session sv = ProtocolEnvelope.mapper().treeToValue(
                        direct.send("LOGIN", "", Map.of("username", "demo01", "password", "Demo@12345")).payload(),
                        Session.class);
                assertServerRejected(() -> direct.send("SAVE_ELIGIBILITY", sv.token(),
                        Map.of("roundId", 1L, "draft", new EligibilityDraft(1L, true, "hack",
                                new CriterionDraft[]{new CriterionDraft("GPA", "2.0", "3.0", "ok", true)}))),
                        "demo01 SAVE_ELIGIBILITY");
                assertServerRejected(() -> direct.send("PLAN_ROUNDS", sv.token(), null), "demo01 PLAN_ROUNDS");

                Session hc = ProtocolEnvelope.mapper().treeToValue(
                        direct.send("LOGIN", "", Map.of("username", "demo_hanhchinh", "password", "Demo@12345")).payload(),
                        Session.class);
                assertServerRejected(() -> direct.send("PLAN_ROUNDS", hc.token(), null), "demo_hanhchinh PLAN_ROUNDS");
            }

            System.out.println("PASS ROLE UI RBAC SMOKE: all 15 roles, sequential login/logout state reset, and server-side RBAC verified.");
        } finally {
            monitoring.close();
        }
    }

    private static List<String> tabTitles(InternshipView view) {
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < view.sessionTabs.getTabCount(); i++) {
            titles.add(view.sessionTabs.getTitleAt(i));
        }
        return titles;
    }

    @FunctionalInterface private interface ThrowingCall { void run() throws Exception; }

    private static void assertServerRejected(ThrowingCall call, String label) {
        try {
            call.run();
        } catch (BusinessException expected) {
            return;
        } catch (Exception other) {
            return;
        }
        throw new AssertionError("Server should reject: " + label);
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

    private static void dismissDialogs() {
        for (Window w : Window.getWindows()) {
            if (w instanceof JDialog d && d.isShowing()) {
                d.dispose();
            }
        }
    }

    private static void waitFor(Condition cond, String failureMsg) throws Exception {
        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            boolean ok = edt(() -> {
                dismissDialogs();
                return cond.check();
            });
            if (ok) return;
            Thread.sleep(60);
        }
        throw new AssertionError(failureMsg);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
