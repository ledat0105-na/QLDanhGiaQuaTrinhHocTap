package vn.quanlythuctap.server.model;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowStore.ManagedAccount;

import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles 6-digit OTP generation, Gmail SMTP delivery (with dev-log fallback when SMTP is not configured),
 * strict 60-second OTP expiration, and password reset.
 */
public final class OtpPasswordResetService {
    public static final int OTP_TTL_SECONDS = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(5);

    public record RequestResult(boolean sent, int expiresInSeconds, String delivery, String message, String devOtp) {}
    public record VerifyResult(boolean verified, String resetToken) {}

    private record OtpEntry(long accountId, String username, String email, String code,
                            Instant expiresAt, int attempts) {}
    private record ResetEntry(long accountId, String username, Instant expiresAt) {}

    private final WorkflowStore store;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, OtpEntry> pendingOtps = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ResetEntry> resetTokens = new ConcurrentHashMap<>();

    public OtpPasswordResetService(WorkflowStore store) {
        this(store, Clock.systemUTC());
    }

    public OtpPasswordResetService(WorkflowStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public RequestResult requestOtp(String rawUsername, String rawEmail) throws SQLException, BusinessException {
        String username = clean(rawUsername);
        String email = clean(rawEmail);
        if (username.isEmpty() || email.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng nhập tên đăng nhập và email đã đăng ký.");
        }
        ManagedAccount account = store.listManagedAccounts().stream()
                .filter(a -> "HOAT_DONG".equals(a.status()))
                .filter(a -> a.username().equalsIgnoreCase(username))
                .findFirst()
                .orElse(null);
        if (account == null || account.email() == null || !account.email().trim().equalsIgnoreCase(email)) {
            throw new BusinessException("Tên đăng nhập hoặc email đã đăng ký không đúng.");
        }

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        Instant expiresAt = clock.instant().plusSeconds(OTP_TTL_SECONDS);
        String key = account.username().toLowerCase(Locale.ROOT);
        pendingOtps.put(key, new OtpEntry(account.id(), account.username(), account.email().trim(), code, expiresAt, 0));

        boolean smtpSent = trySendGmailOtp(account.email().trim(), account.username(), code);
        if (smtpSent) {
            return new RequestResult(true, OTP_TTL_SECONDS, "SMTP",
                    "Mã OTP 6 chữ số đã được gửi tới " + account.email().trim() + " (hiệu lực 60 giây).", null);
        }
        if (isProduction()) {
            pendingOtps.remove(key);
            throw new BusinessException("Hệ thống chưa cấu hình máy chủ gửi Gmail (SMTP_USER / SMTP_PASS).");
        }
        System.out.printf("[OTP-DEV] username=%s email=%s otp=%s (hiệu lực %ds)%n",
                account.username(), account.email().trim(), code, OTP_TTL_SECONDS);
        return new RequestResult(true, OTP_TTL_SECONDS, "LOCAL_LOG",
                "Server chưa cấu hình Gmail SMTP (SMTP_USER/SMTP_PASS) nên mã OTP được hiển thị ở log server.", code);
    }

    public VerifyResult verifyOtp(String rawUsername, String rawOtp) throws BusinessException {
        String username = clean(rawUsername);
        String otp = clean(rawOtp);
        if (username.isEmpty() || !otp.matches("\\d{6}")) {
            throw new IllegalArgumentException("Mã OTP phải gồm đúng 6 chữ số.");
        }
        String key = username.toLowerCase(Locale.ROOT);
        OtpEntry entry = pendingOtps.get(key);
        if (entry == null) {
            throw new BusinessException("Chưa có yêu cầu OTP hoặc mã OTP đã hết hiệu lực. Vui lòng gửi lại mã.");
        }
        if (clock.instant().isAfter(entry.expiresAt())) {
            pendingOtps.remove(key, entry);
            throw new BusinessException("Mã OTP đã hết hạn (quá 60 giây). Vui lòng gửi lại mã mới.");
        }
        if (!entry.code().equals(otp)) {
            int nextAttempts = entry.attempts() + 1;
            if (nextAttempts >= MAX_ATTEMPTS) {
                pendingOtps.remove(key, entry);
                throw new BusinessException("Nhập sai mã OTP quá 5 lần. Vui lòng gửi lại mã mới.");
            }
            pendingOtps.put(key, new OtpEntry(entry.accountId(), entry.username(), entry.email(),
                    entry.code(), entry.expiresAt(), nextAttempts));
            throw new BusinessException("Mã OTP không chính xác.");
        }
        pendingOtps.remove(key, entry);
        String resetToken = UUID.randomUUID().toString();
        resetTokens.put(resetToken, new ResetEntry(entry.accountId(), entry.username(),
                clock.instant().plus(RESET_TOKEN_TTL)));
        return new VerifyResult(true, resetToken);
    }

    public Map<String, Object> resetPassword(String rawUsername, String rawResetToken, char[] newPassword)
            throws SQLException, BusinessException {
        try {
            String username = clean(rawUsername);
            String token = clean(rawResetToken);
            if (username.isEmpty() || token.isEmpty()) {
                throw new IllegalArgumentException("Thiếu phiên xác thực đặt lại mật khẩu.");
            }
            ResetEntry entry = resetTokens.get(token);
            if (entry == null || !entry.username().equalsIgnoreCase(username)) {
                throw new BusinessException("Phiên đặt lại mật khẩu không hợp lệ hoặc đã được sử dụng.");
            }
            if (clock.instant().isAfter(entry.expiresAt())) {
                resetTokens.remove(token, entry);
                throw new BusinessException("Phiên đặt lại mật khẩu đã hết hạn. Vui lòng thực hiện lại.");
            }
            Passwords.validate(newPassword);
            String hash = Passwords.encode(newPassword);
            store.resetPassword(entry.accountId(), hash);
            resetTokens.remove(token, entry);
            return Map.of("reset", true, "username", entry.username());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        } finally {
            if (newPassword != null) Arrays.fill(newPassword, '\0');
        }
    }

    private boolean trySendGmailOtp(String toEmail, String username, String code) throws BusinessException {
        String smtpUser = config("smtp.user", "SMTP_USER", "");
        String smtpPass = config("smtp.pass", "SMTP_PASS", "");
        if (smtpUser.isEmpty() || smtpPass.isEmpty()) {
            return false;
        }
        String host = config("smtp.host", "SMTP_HOST", "smtp.gmail.com");
        int port = Integer.parseInt(config("smtp.port", "SMTP_PORT", "587"));
        String from = config("smtp.from", "SMTP_FROM", smtpUser);

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setUsername(smtpUser);
        sender.setPassword(smtpPass);
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "5000");

        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setFrom(from);
        msg.setTo(toEmail);
        msg.setSubject("[Quản lý Thực tập] Mã OTP đặt lại mật khẩu");
        msg.setText("Xin chào " + username + ",\n\n"
                + "Mã OTP đặt lại mật khẩu của bạn là: " + code + "\n"
                + "Mã có hiệu lực trong " + OTP_TTL_SECONDS + " giây.\n\n"
                + "Nếu bạn không yêu cầu đặt lại mật khẩu, vui lòng bỏ qua email này.");
        try {
            sender.send(msg);
            return true;
        } catch (Exception e) {
            throw new BusinessException("Không gửi được email OTP qua Gmail SMTP: " + e.getMessage());
        }
    }

    private static boolean isProduction() {
        String env = config("internship.env", "INTERNSHIP_ENV", "DEVELOPMENT");
        return "PRODUCTION".equalsIgnoreCase(env);
    }

    private static String config(String prop, String envName, String fallback) {
        String p = System.getProperty(prop);
        if (p != null && !p.isBlank()) return p.trim();
        String e = System.getenv(envName);
        if (e != null && !e.isBlank()) return e.trim();
        return fallback;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
