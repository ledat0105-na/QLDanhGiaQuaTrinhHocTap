package vn.quanlythuctap.client;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AuthHardeningConfig;
import vn.quanlythuctap.server.model.AuthHardeningService;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoAuthHardeningStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.awt.Window;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Swing UI smoke tests cho Mục 6:
 * - Hộp thoại ChangePasswordDialog (chế độ ép đổi + thông báo lỗi thân thiện + xóa trắng JPasswordField)
 * - AccountManagementWindow hiện tab "Tài khoản bị khóa" và nút "Đặt lại mật khẩu" chỉ cho QUAN_TRI, ẩn với vai trò khác.
 */
class AuthHardeningUiSmokeTest {

    @FunctionalInterface
    private interface Condition {
        boolean check() throws Exception;
    }

    @Test
    void changePasswordDialogAndAdminLockWindowWorkOverUnifiedSocket() throws Exception {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "Swing UI test requires non-headless environment");

        Path tempDir = Files.createTempDirectory("auth-ui-smoke-");
        var catalog = new DemoAcademicCatalogStore();
        var store = new DemoStore(catalog);
        var sessions = new InMemorySessionStore();
        var authStore = new DemoAuthHardeningStore();
        var cfg = new AuthHardeningConfig(true, true, 5, 0, true, 2, 300, 60, 2, 300, 5, 300, 300, false);
        var limiter = LoginRateLimiter.fromConfig(cfg);
        var authService = new AuthHardeningService(store, authStore, sessions, cfg);
        var monitoring = new MonitoringEngine(tempDir.resolve("mon.log"));
        var clientSessions = new ClientSessionManager();
        var dispatcher = new RequestDispatcher(
                new InternshipController(store, sessions, limiter),
                null, null, clientSessions, monitoring, limiter)
                .withAcademicStores(catalog, null, null)
                .withWorkflowServices(store, null, null, null, null)
                .withSessionStore(sessions)
                .withAuthHardening(authService);

        try (var server = new UnifiedSocketServer("127.0.0.1", 0, 50, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(),
                clientSessions, dispatcher, monitoring);
             var socket = new UnifiedSocketClient("127.0.0.1", server.port())) {
            socket.connect();

            // 1. Khóa một tài khoản demo09 bằng 2 lần sai (maxFailures=2)
            for (int i = 0; i < 2; i++) {
                try {
                    socket.send("LOGIN", "", Map.of("username", "demo09", "password", "WrongPass!"));
                } catch (Exception ignored) {
                }
            }

            // 2. Đăng nhập QUAN_TRI và kiểm tra AccountManagementWindow có đủ tab "Tài khoản bị khóa" + nút "Đặt lại mật khẩu"
            Session admin = ProtocolEnvelope.mapper().treeToValue(
                    socket.send("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345")).payload(),
                    Session.class);
            AcademicCatalogApi api = new AcademicCatalogApi(socket);

            JFrame owner = edt(() -> new JFrame("AuthUI"));
            try {
                AtomicReference<AccountManagementWindow> adminWinRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new AccountManagementWindow(owner, api, admin);
                    adminWinRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> adminWinRef.get() != null && adminWinRef.get().isVisible(),
                        "AccountManagementWindow (admin) did not appear");
                var adminWin = adminWinRef.get();
                edt(() -> {
                    assertThat(adminWin.tabs.getTabCount()).isEqualTo(3);
                    assertThat(adminWin.tabs.getTitleAt(2)).isEqualTo("Tài khoản bị khóa");
                    assertThat(adminWin.accountResetPassword.getText()).isEqualTo("Đặt lại mật khẩu");
                    adminWin.tabs.setSelectedIndex(2);
                    return null;
                });
                waitFor(() -> adminWin.lockedTable.getRowCount() >= 1,
                        "Locked accounts table did not load demo09");
                edt(() -> {
                    assertThat(adminWin.lockedTable.getValueAt(0, 0)).isEqualTo("demo09");
                    adminWin.dispose();
                    return null;
                });

                // 3. Vai trò NHAN_VIEN_DAO_TAO không thấy tab tài khoản hệ thống hay tab tài khoản bị khóa
                Session pdt = ProtocolEnvelope.mapper().treeToValue(
                        socket.send("LOGIN", "", Map.of("username", "demo_pdt", "password", "Demo@12345")).payload(),
                        Session.class);
                AtomicReference<AccountManagementWindow> pdtWinRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var w = new AccountManagementWindow(owner, api, pdt);
                    pdtWinRef.set(w);
                    w.setVisible(true);
                });
                waitFor(() -> pdtWinRef.get() != null && pdtWinRef.get().isVisible(),
                        "AccountManagementWindow (pdt) did not appear");
                edt(() -> {
                    assertThat(pdtWinRef.get().tabs.getTabCount()).isEqualTo(1);
                    pdtWinRef.get().dispose();
                    return null;
                });

                // 4. Admin đặt lại mật khẩu cho demo08 -> đăng nhập vào phiên hạn chế -> mở ChangePasswordDialog (forced=true)
                var resetPayload = socket.send("AUTH_ADMIN_RESET_PASSWORD", admin.token(), Map.of("accountId", 8L)).payload();
                String tempPwd = resetPayload.path("temporaryPassword").asText();
                var loginPayload = socket.send("LOGIN", "", Map.of("username", "demo08", "password", tempPwd)).payload();
                assertThat(loginPayload.path("mustChangePassword").asBoolean()).isTrue();
                String restrictedToken = loginPayload.path("token").asText();

                AtomicReference<ChangePasswordDialog> dlgRef = new AtomicReference<>();
                SwingUtilities.invokeLater(() -> {
                    var d = new ChangePasswordDialog(owner, socket, restrictedToken, true);
                    dlgRef.set(d);
                    d.setVisible(true);
                });
                waitFor(() -> dlgRef.get() != null && dlgRef.get().isVisible(),
                        "ChangePasswordDialog did not appear");
                var dlg = dlgRef.get();

                // Nhập mật khẩu yếu (Demo@12345) -> phải hiển thị lỗi và chưa đóng dialog
                edt(() -> {
                    dlg.currentField.setText(tempPwd);
                    dlg.newField.setText("Demo@12345");
                    dlg.confirmField.setText("Demo@12345");
                    dlg.submitBtn.doClick();
                    return null;
                });
                waitFor(() -> dlg.errorLabel.getText().contains("mặc định") && dlg.submitBtn.isEnabled(),
                        "Expected policy rejection error for Demo@12345");
                assertThat(dlg.isChanged()).isFalse();

                // Nhập mật khẩu hợp lệ -> đổi thành công, xóa trắng trường mật khẩu và đóng hộp thoại
                edt(() -> {
                    dlg.currentField.setText(tempPwd);
                    dlg.newField.setText("mua-xuan-tren-dinh-nui-xanh");
                    dlg.confirmField.setText("mua-xuan-tren-dinh-nui-xanh");
                    dlg.submitBtn.doClick();
                    return null;
                });
                waitFor(() -> dlg.isChanged() && !dlg.isVisible(),
                        "ChangePasswordDialog did not complete successfully");
                edt(() -> {
                    assertThat(dlg.currentField.getPassword()).isEmpty();
                    assertThat(dlg.newField.getPassword()).isEmpty();
                    assertThat(dlg.confirmField.getPassword()).isEmpty();
                    return null;
                });

                // Sau khi đổi mật khẩu, phiên đã được nâng cấp thành phiên đầy đủ
                assertThat(socket.send("ME", restrictedToken, null).success()).isTrue();
            } finally {
                edt(() -> {
                    for (Window w : Window.getWindows()) w.dispose();
                    owner.dispose();
                    return null;
                });
            }
        } finally {
            monitoring.close();
        }
    }

    private static <T> T edt(java.util.concurrent.Callable<T> task) throws Exception {
        final Object[] box = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                box[0] = task.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        @SuppressWarnings("unchecked")
        T res = (T) box[0];
        return res;
    }

    private static void waitFor(Condition cond, String msg) throws Exception {
        long deadline = System.currentTimeMillis() + 8000L;
        while (System.currentTimeMillis() < deadline) {
            if (edt(cond::check)) return;
            Thread.sleep(60);
        }
        throw new AssertionError(msg);
    }
}
