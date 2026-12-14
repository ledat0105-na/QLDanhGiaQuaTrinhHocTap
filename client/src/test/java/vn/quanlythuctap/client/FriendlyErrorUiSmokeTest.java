package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.SwingErrorMessages;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Swing UI smoke verifying friendly Vietnamese messages for RATE_LIMITED,
 * "hệ thống đang bận", and DB connection pool timeout errors.
 */
class FriendlyErrorUiSmokeTest {

    @Test
    void swingDisplaysFriendlyMessagesForRateLimitBusyAndDbTimeout() throws Exception {
        // 1. Live socket test: trigger RATE_LIMITED via repeated wrong logins through UnifiedRemoteAdapter
        DemoStore store = new DemoStore();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, SocketEventListener.NOOP);

        AtomicReference<String> renderedRateLimit = new AtomicReference<>();
        AtomicReference<String> renderedBusy = new AtomicReference<>();
        AtomicReference<String> renderedDbTimeout = new AtomicReference<>();

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions, dispatcher, SocketEventListener.NOOP);
             UnifiedSocketClient sock = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedRemoteAdapter adapter = new UnifiedRemoteAdapter(sock)) {

            BusinessException rateLimitEx = null;
            for (int i = 0; i < 8; i++) {
                try {
                    adapter.login("demo01", "WrongPass99!".toCharArray());
                } catch (BusinessException ex) {
                    rateLimitEx = ex;
                }
            }
            assertThat(rateLimitEx).isNotNull();
            final String liveRateMsg = rateLimitEx.getMessage();

            // 2. Render all 3 error states into real Swing JLabel components on EDT
            SwingUtilities.invokeAndWait(() -> {
                JLabel errorLabel = new JLabel();

                errorLabel.setText(liveRateMsg);
                renderedRateLimit.set(errorLabel.getText());

                errorLabel.setText(SwingErrorMessages.toFriendlyMessage("RATE_LIMITED",
                        "Hệ thống đang bận xử lý nhiều yêu cầu đăng nhập, vui lòng thử lại sau giây lát."));
                renderedBusy.set(errorLabel.getText());

                errorLabel.setText(SwingErrorMessages.toFriendlyMessage("DATABASE_ERROR",
                        "HikariPool-1 - Connection is not available, request timed out after 5000ms."));
                renderedDbTimeout.set(errorLabel.getText());
            });
        }

        assertThat(renderedRateLimit.get()).isEqualTo(SwingErrorMessages.MSG_RATE_LIMITED);
        assertThat(renderedBusy.get()).isEqualTo(SwingErrorMessages.MSG_SYSTEM_BUSY);
        assertThat(renderedDbTimeout.get()).isEqualTo(SwingErrorMessages.MSG_DB_TIMEOUT);
        assertThat(renderedDbTimeout.get()).doesNotContain("HikariPool").doesNotContain("5000ms");

        // Normal business validation messages are preserved verbatim
        assertThat(SwingErrorMessages.toFriendlyMessage("VALIDATION_ERROR", "Sai tên đăng nhập hoặc mật khẩu."))
                .isEqualTo("Sai tên đăng nhập hoặc mật khẩu.");

        // Mục 1d: Distributed slowdown notice + busy overload message
        assertThat(SwingErrorMessages.toFriendlyMessage("RATE_LIMITED",
                "Hệ thống đang bận xử lý nhiều yêu cầu đăng nhập cùng lúc. Vui lòng thử lại sau giây lát."))
                .isEqualTo(SwingErrorMessages.MSG_SYSTEM_BUSY);
        String slowNotice = SwingErrorMessages.formatLoginDelayedNotice(1500L);
        assertThat(slowNotice).contains("làm chậm").contains("1.5 giây").contains("nhiều địa chỉ IP");
    }
}
