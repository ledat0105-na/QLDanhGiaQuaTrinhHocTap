package vn.quanlythuctap.server.notification;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import vn.quanlythuctap.server.notification.AsyncEmailNotificationService.EventKind;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 2.3 verification using local fake SMTP (GreenMail):
 * disabled-by-default, async delivery, user opt-out, bounded retry on failure, and email masking.
 */
class AsyncEmailNotificationServiceTest {

    @RegisterExtension
    static GreenMailExtension greenMail = new GreenMailExtension(ServerSetupTest.SMTP.dynamicPort())
            .withConfiguration(GreenMailConfiguration.aConfig().withDisabledAuthentication());

    private JavaMailSenderImpl senderFor(int port) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(port);
        var props = sender.getJavaMailProperties();
        props.put("mail.smtp.connectiontimeout", "1000");
        props.put("mail.smtp.timeout", "1000");
        return sender;
    }

    @Test
    void disabledByDefaultDoesNotSendAnyEmail() throws Exception {
        try (AsyncEmailNotificationService svc = new AsyncEmailNotificationService(
                false, "no-reply@example.invalid", senderFor(greenMail.getSmtp().getPort()), 2, 20)) {
            boolean queued = svc.enqueue(1L, "sv01@example.invalid", EventKind.DOSSIER_STATUS_CHANGED,
                    "Cập nhật hồ sơ", "Hồ sơ của bạn đã chuyển trạng thái.");
            assertThat(queued).isFalse();
            assertThat(svc.skippedCount()).isEqualTo(1);
            assertThat(greenMail.getReceivedMessages()).isEmpty();
        }
    }

    @Test
    void enabledDeliversAsyncRespectsOptOutRetriesOnFailureAndMasksEmail() throws Exception {
        greenMail.purgeEmailFromAllMailboxes();
        try (AsyncEmailNotificationService svc = new AsyncEmailNotificationService(
                true, "no-reply@example.invalid", senderFor(greenMail.getSmtp().getPort()), 2, 20)) {
            // 1. User 2 opts out -> must be skipped
            svc.setOptOut(2L, true);
            assertThat(svc.enqueue(2L, "sv02@example.invalid", EventKind.DEADLINE_APPROACHING,
                    "Sắp đến hạn", "Còn 2 ngày.")).isFalse();

            // 2. User 1 receives status change & overdue alert asynchronously via GreenMail
            assertThat(svc.enqueue(1L, "sv01@example.invalid", EventKind.DOSSIER_STATUS_CHANGED,
                    "Hồ sơ đã duyệt", "Hồ sơ thực tập đã được Trưởng khoa phê duyệt.")).isTrue();
            assertThat(svc.enqueue(1L, "sv01@example.invalid", EventKind.DEADLINE_OVERDUE,
                    "Quá hạn bổ sung", "Hồ sơ đã quá hạn bổ sung.")).isTrue();

            assertThat(greenMail.waitForIncomingEmail(5000, 2)).isTrue();
            long waitDeadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < waitDeadline && svc.sentCount() < 2) {
                Thread.sleep(20);
            }
            assertThat(svc.sentCount()).isEqualTo(2);
            assertThat(greenMail.getReceivedMessages()).hasSize(2);
        }

        // 3. Bounded retry on unreachable SMTP port -> fails cleanly without hanging
        try (AsyncEmailNotificationService failing = new AsyncEmailNotificationService(
                true, "no-reply@example.invalid", senderFor(1), 2, 10)) {
            assertThat(failing.enqueue(3L, "sv03@example.invalid", EventKind.DEADLINE_OVERDUE,
                    "Test retry", "Body")).isTrue();
            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline && failing.failedCount() == 0) {
                Thread.sleep(30);
            }
            assertThat(failing.failedCount()).isEqualTo(1);
        }

        // 4. Email masking never logs raw email address
        assertThat(AsyncEmailNotificationService.maskEmail("nguyenvana@university.edu.vn"))
                .isEqualTo("n***@university.edu.vn");
    }
}
