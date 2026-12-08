package vn.quanlythuctap.server.notification;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded asynchronous email notification dispatcher for dossier status changes and deadlines.
 * Disabled by default ({@code EMAIL_NOTIFICATIONS_ENABLED=false}), supports per-user opt-out,
 * bounded retry with backoff, and masks recipient addresses in all log output.
 */
public final class AsyncEmailNotificationService implements AutoCloseable {
    public enum EventKind { DOSSIER_STATUS_CHANGED, DEADLINE_APPROACHING, DEADLINE_OVERDUE }

    public record EmailTask(long recipientAccountId, String recipientEmail, EventKind kind,
                            String subject, String body, int attempt) {}

    private final boolean enabled;
    private final String fromAddress;
    private final JavaMailSender mailSender;
    private final int maxRetries;
    private final long retryDelayMs;
    private final ArrayBlockingQueue<EmailTask> queue = new ArrayBlockingQueue<>(1024);
    private final Set<Long> optedOutAccounts = ConcurrentHashMap.newKeySet();
    private final AtomicLong sentCount = new AtomicLong();
    private final AtomicLong failedCount = new AtomicLong();
    private final AtomicLong skippedCount = new AtomicLong();
    private volatile boolean running = true;
    private final Thread worker;

    public static AsyncEmailNotificationService fromEnv() {
        boolean enabled = Boolean.parseBoolean(env("EMAIL_NOTIFICATIONS_ENABLED", "false"));
        String from = env("SMTP_FROM", "no-reply@quanlythuctap.local");
        if (!enabled) {
            return new AsyncEmailNotificationService(false, from, null, 3, 200);
        }
        String host = env("SMTP_HOST", "localhost");
        int port = Integer.parseInt(env("SMTP_PORT", "587"));
        String user = env("SMTP_USER", "");
        String pass = env("SMTP_PASSWORD", "");
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        if (!user.isBlank()) {
            sender.setUsername(user);
            sender.setPassword(pass);
        }
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", String.valueOf(!user.isBlank()));
        props.put("mail.smtp.starttls.enable", env("SMTP_STARTTLS", "true"));
        props.put("mail.smtp.connectiontimeout", "3000");
        props.put("mail.smtp.timeout", "3000");
        return new AsyncEmailNotificationService(true, from, sender, 3, 200);
    }

    public AsyncEmailNotificationService(boolean enabled, String fromAddress, JavaMailSender mailSender,
                                         int maxRetries, long retryDelayMs) {
        this.enabled = enabled;
        this.fromAddress = fromAddress == null || fromAddress.isBlank() ? "no-reply@quanlythuctap.local" : fromAddress;
        this.mailSender = mailSender;
        this.maxRetries = Math.max(1, maxRetries);
        this.retryDelayMs = Math.max(10, retryDelayMs);
        this.worker = new Thread(this::drainLoop, "async-email-notifier");
        this.worker.setDaemon(true);
        if (enabled) {
            this.worker.start();
        }
    }

    public boolean isEnabled() { return enabled; }

    public void setOptOut(long accountId, boolean optOut) {
        if (optOut) optedOutAccounts.add(accountId);
        else optedOutAccounts.remove(accountId);
    }

    public boolean isOptedOut(long accountId) {
        return optedOutAccounts.contains(accountId);
    }

    /** Enqueues a notification asynchronously. Never throws or blocks caller threads. */
    public boolean enqueue(long recipientAccountId, String recipientEmail, EventKind kind, String subject, String body) {
        if (!enabled || mailSender == null) {
            skippedCount.incrementAndGet();
            return false;
        }
        if (optedOutAccounts.contains(recipientAccountId)) {
            skippedCount.incrementAndGet();
            return false;
        }
        if (recipientEmail == null || recipientEmail.isBlank() || !recipientEmail.contains("@")
                || containsHeaderInjection(recipientEmail)
                || containsHeaderInjection(subject)
                || containsHeaderInjection(fromAddress)) {
            skippedCount.incrementAndGet();
            return false;
        }
        String safeSubject = subject == null ? "" : subject.trim();
        String safeBody = vn.quanlythuctap.server.monitoring.AuditLogService.redact(body == null ? "" : body);
        boolean offered = queue.offer(new EmailTask(recipientAccountId, recipientEmail.trim(), kind, safeSubject, safeBody, 1));
        if (!offered) skippedCount.incrementAndGet();
        return offered;
    }

    static boolean containsHeaderInjection(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r' || c == '\n' || c == '\0') return true;
        }
        return false;
    }

    public long sentCount() { return sentCount.get(); }
    public long failedCount() { return failedCount.get(); }
    public long skippedCount() { return skippedCount.get(); }

    private void drainLoop() {
        while (running || !queue.isEmpty()) {
            try {
                EmailTask task = queue.poll(100, TimeUnit.MILLISECONDS);
                if (task == null) continue;
                deliverWithRetry(task);
            } catch (InterruptedException e) {
                if (!running) break;
            }
        }
    }

    private void deliverWithRetry(EmailTask task) {
        for (int attempt = task.attempt(); attempt <= maxRetries; attempt++) {
            try {
                SimpleMailMessage msg = new SimpleMailMessage();
                msg.setFrom(fromAddress);
                msg.setTo(task.recipientEmail());
                msg.setSubject(task.subject());
                msg.setText(task.body());
                mailSender.send(msg);
                sentCount.incrementAndGet();
                return;
            } catch (Exception e) {
                if (attempt >= maxRetries) {
                    failedCount.incrementAndGet();
                    System.err.println("[EmailNotify] Failed after " + maxRetries + " attempts for "
                            + maskEmail(task.recipientEmail()) + " (" + task.kind() + ")");
                    return;
                }
                try { Thread.sleep(retryDelayMs * attempt); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    failedCount.incrementAndGet();
                    return;
                }
            }
        }
    }

    /** Masks email address before any logging so PII never appears in logs. */
    public static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "***";
        int at = email.indexOf('@');
        if (at <= 1) return "***" + email.substring(at);
        return email.charAt(0) + "***" + email.substring(at);
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v.trim();
    }

    @Override
    public void close() {
        running = false;
        worker.interrupt();
    }
}
