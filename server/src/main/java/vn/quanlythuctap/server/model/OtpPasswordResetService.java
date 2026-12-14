package vn.quanlythuctap.server.model;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowStore.ManagedAccount;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles 6-digit OTP generation, Gmail SMTP delivery, strict 60-second expiration,
 * neutral anti-enumeration responses, OTP request rate limiting, salted SHA-256 OTP hashing,
 * indexed account lookup, and 256-bit single-use reset tokens.
 */
public final class OtpPasswordResetService {
    public static final int OTP_TTL_SECONDS = 60;
    public static final String NEUTRAL_MESSAGE =
            "Nếu tên đăng nhập và email khớp với tài khoản đang hoạt động, mã OTP 6 chữ số đã được gửi (hiệu lực 60 giây).";
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    private static final Duration REQUEST_COOLDOWN = Duration.ofSeconds(30);
    private static final Duration REQUEST_WINDOW = Duration.ofMinutes(10);
    private static final int MAX_REQUESTS_PER_WINDOW = 5;
    private static final Duration RESET_TOKEN_TTL = Duration.ofMinutes(5);

    public record RequestResult(boolean sent, int expiresInSeconds, String delivery, String message, String devOtp) {}
    public record VerifyResult(boolean verified, String resetToken) {}

    private record OtpEntry(long accountId, String username, byte[] salt, byte[] otpHash,
                            Instant expiresAt, int attempts) {}
    private record RequestThrottle(Instant windowStart, int count, Instant lastRequestedAt) {}
    private record ResetEntry(long accountId, String username, Instant expiresAt) {}

    private final WorkflowStore store;
    private final Clock clock;
    private volatile AuthHardeningConfig authConfig = AuthHardeningConfig.demoDefaults();
    private volatile AuthHardeningStore authHardeningStore;
    private volatile SessionStore sessionStore;
    private final SecureRandom random = new SecureRandom();
    private final ConcurrentHashMap<String, OtpEntry> pendingOtps = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RequestThrottle> requestThrottles = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ResetEntry> resetTokens = new ConcurrentHashMap<>();

    public OtpPasswordResetService(WorkflowStore store) {
        this(store, Clock.systemUTC());
    }

    public OtpPasswordResetService(WorkflowStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public OtpPasswordResetService withAuthHardeningConfig(AuthHardeningConfig config) {
        if (config != null) {
            this.authConfig = config;
        }
        return this;
    }

    public OtpPasswordResetService withAuthHardening(
            AuthHardeningConfig config,
            AuthHardeningStore authHardeningStore,
            SessionStore sessionStore
    ) {
        if (config != null) this.authConfig = config;
        this.authHardeningStore = authHardeningStore;
        this.sessionStore = sessionStore;
        return this;
    }

    public RequestResult requestOtp(String rawUsername, String rawEmail) throws SQLException, BusinessException {
        String username = clean(rawUsername);
        String email = clean(rawEmail);
        if (username.isEmpty() || email.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng nhập tên đăng nhập và email đã đăng ký.");
        }

        enforceRequestRateLimit(username);

        ManagedAccount account = store.findManagedAccountByUsername(username)
                .filter(a -> "HOAT_DONG".equals(a.status()))
                .filter(a -> a.email() != null && a.email().trim().equalsIgnoreCase(email))
                .orElse(null);

        if (account == null) {
            // Neutral response: never disclose whether username or email exists
            return new RequestResult(true, OTP_TTL_SECONDS, "NEUTRAL", NEUTRAL_MESSAGE, null);
        }

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        byte[] hash = hashOtp(salt, code);
        Instant expiresAt = clock.instant().plusSeconds(OTP_TTL_SECONDS);
        pendingOtps.put(account.username(), new OtpEntry(account.id(), account.username(), salt, hash, expiresAt, 0));

        boolean smtpSent = trySendGmailOtp(account.email().trim(), account.username(), code);
        if (smtpSent) {
            return new RequestResult(true, OTP_TTL_SECONDS, "SMTP", NEUTRAL_MESSAGE, null);
        }
        if (isProduction()) {
            pendingOtps.remove(account.username());
            throw new BusinessException("Hệ thống chưa cấu hình máy chủ gửi Gmail (SMTP_USER / SMTP_PASS).");
        }
        return new RequestResult(true, OTP_TTL_SECONDS, "LOCAL_DEV", NEUTRAL_MESSAGE, code);
    }

    public VerifyResult verifyOtp(String rawUsername, String rawOtp) throws BusinessException {
        String username = clean(rawUsername);
        String otp = clean(rawOtp);
        if (username.isEmpty() || !otp.matches("\\d{6}")) {
            throw new IllegalArgumentException("Mã OTP phải gồm đúng 6 chữ số.");
        }
        OtpEntry entry = pendingOtps.get(username);
        if (entry == null) {
            throw new BusinessException("Chưa có yêu cầu OTP hoặc mã OTP đã hết hiệu lực. Vui lòng gửi lại mã.");
        }
        if (clock.instant().isAfter(entry.expiresAt())) {
            pendingOtps.remove(username, entry);
            throw new BusinessException("Mã OTP đã hết hạn (quá 60 giây). Vui lòng gửi lại mã mới.");
        }
        byte[] candidateHash = hashOtp(entry.salt(), otp);
        if (!MessageDigest.isEqual(entry.otpHash(), candidateHash)) {
            int nextAttempts = entry.attempts() + 1;
            if (nextAttempts >= MAX_VERIFY_ATTEMPTS) {
                pendingOtps.remove(username, entry);
                throw new BusinessException("Nhập sai mã OTP quá 5 lần. Vui lòng gửi lại mã mới.");
            }
            pendingOtps.put(username, new OtpEntry(entry.accountId(), entry.username(), entry.salt(),
                    entry.otpHash(), entry.expiresAt(), nextAttempts));
            throw new BusinessException("Mã OTP không chính xác.");
        }
        pendingOtps.remove(username, entry);
        String resetToken = SessionStore.generateToken256();
        resetTokens.put(SessionStore.hashToken(resetToken),
                new ResetEntry(entry.accountId(), entry.username(), clock.instant().plus(RESET_TOKEN_TTL)));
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
            String tokenHash = SessionStore.hashToken(token);
            ResetEntry entry = resetTokens.get(tokenHash);
            if (entry == null || !entry.username().equals(username)) {
                throw new BusinessException("Phiên đặt lại mật khẩu không hợp lệ hoặc đã được sử dụng.");
            }
            if (clock.instant().isAfter(entry.expiresAt())) {
                resetTokens.remove(tokenHash, entry);
                throw new BusinessException("Phiên đặt lại mật khẩu đã hết hạn. Vui lòng thực hiện lại.");
            }
            var currentAccount = store.byId(entry.accountId());
            String previousHash = currentAccount == null ? null : currentAccount.hash();
            if (authConfig.passwordPolicyEnabled()) {
                var managed = store.findManagedAccountByUsername(entry.username()).orElse(null);
                java.util.List<String> recentHashes = authHardeningStore == null
                        ? java.util.List.of()
                        : authHardeningStore.recentPasswordHashes(entry.accountId(), authConfig.passwordHistorySize());
                PasswordPolicy.validate(newPassword, PasswordPolicy.Context.forChange(
                        entry.username(),
                        managed == null ? null : managed.fullName(),
                        managed == null ? null : managed.email(),
                        previousHash,
                        recentHashes
                ));
            } else {
                Passwords.validate(newPassword);
            }
            String hash = Passwords.encode(newPassword);
            store.resetPassword(entry.accountId(), hash);
            if (authHardeningStore != null) {
                authHardeningStore.recordPasswordChange(
                        entry.accountId(),
                        previousHash,
                        hash,
                        false,
                        clock.instant(),
                        authConfig.passwordHistorySize()
                );
            }
            if (sessionStore != null) {
                sessionStore.revokeAllForAccount(entry.accountId());
            }
            resetTokens.remove(tokenHash, entry);
            return Map.of("reset", true, "username", entry.username());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        } finally {
            if (newPassword != null) Arrays.fill(newPassword, '\0');
        }
    }

    private void enforceRequestRateLimit(String username) throws BusinessException {
        String key = username.toLowerCase(Locale.ROOT);
        Instant now = clock.instant();
        RequestThrottle prev = requestThrottles.get(key);
        if (prev != null) {
            if (Duration.between(prev.lastRequestedAt(), now).compareTo(REQUEST_COOLDOWN) < 0) {
                throw new BusinessException("Vui lòng chờ ít nhất 30 giây trước khi gửi lại mã OTP.");
            }
            if (Duration.between(prev.windowStart(), now).compareTo(REQUEST_WINDOW) < 0) {
                if (prev.count() >= MAX_REQUESTS_PER_WINDOW) {
                    throw new BusinessException("Bạn đã yêu cầu OTP quá số lần quy định. Vui lòng thử lại sau ít phút.");
                }
                requestThrottles.put(key, new RequestThrottle(prev.windowStart(), prev.count() + 1, now));
                return;
            }
        }
        requestThrottles.put(key, new RequestThrottle(now, 1, now));
    }

    private static byte[] hashOtp(byte[] salt, String otp) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            md.update(otp.getBytes(StandardCharsets.UTF_8));
            return md.digest();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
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
