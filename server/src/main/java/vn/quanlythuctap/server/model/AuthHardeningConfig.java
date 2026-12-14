package vn.quanlythuctap.server.model;

import java.util.Locale;

/**
 * Cấu hình tăng cường bảo mật đăng nhập/mật khẩu.
 * <p>
 * Quy tắc mặc định an toàn:
 * <ul>
 *   <li>Ở chế độ DEMO ({@code INTERNSHIP_MODE=demo}) hoặc {@code APP_ENV != PRODUCTION}:
 *       toàn bộ các ràng buộc tự động mới (chính sách mật khẩu khi tạo/đặt lại, ép đổi mật khẩu lần đầu,
 *       khóa lũy tiến) TẮT mặc định để giữ nguyên vẹn kịch bản demo ({@code demo01}, {@code demo_pdt}, {@code Demo@12345}).</li>
 *   <li>Ở {@code APP_ENV=PRODUCTION} (với {@code INTERNSHIP_MODE=mysql}): BẬT mặc định.</li>
 *   <li>Mọi cờ đều có thể bật/tắt tường minh bằng biến môi trường hoặc system property (để kiểm thử hoặc tùy biến triển khai).</li>
 * </ul>
 */
public record AuthHardeningConfig(
        boolean passwordPolicyEnabled,
        boolean forcePasswordChangeEnabled,
        int passwordHistorySize,
        int passwordMaxAgeDays,
        boolean progressiveLockoutEnabled,
        int lockoutMaxFailures,
        long lockoutWindowSeconds,
        long lockoutBaseSeconds,
        int lockoutMultiplier,
        long lockoutMaxSeconds,
        int changePasswordMaxAttempts,
        long changePasswordWindowSeconds,
        long changePasswordLockoutSeconds,
        boolean production
) {
    public static final int DEFAULT_PASSWORD_HISTORY_SIZE = 5;
    public static final int DEFAULT_PASSWORD_MAX_AGE_DAYS = 0;
    public static final int DEFAULT_LOCKOUT_MAX_FAILURES = 5;
    public static final long DEFAULT_LOCKOUT_WINDOW_SECONDS = 300L;
    public static final long DEFAULT_LOCKOUT_BASE_SECONDS = 60L;
    public static final int DEFAULT_LOCKOUT_MULTIPLIER = 2;
    public static final long DEFAULT_LOCKOUT_MAX_SECONDS = 3600L;
    public static final int DEFAULT_CHANGE_PASSWORD_MAX_ATTEMPTS = 5;
    public static final long DEFAULT_CHANGE_PASSWORD_WINDOW_SECONDS = 300L;
    public static final long DEFAULT_CHANGE_PASSWORD_LOCKOUT_SECONDS = 300L;

    public AuthHardeningConfig {
        passwordHistorySize = Math.max(0, Math.min(20, passwordHistorySize));
        passwordMaxAgeDays = Math.max(0, passwordMaxAgeDays);
        lockoutMaxFailures = Math.max(2, lockoutMaxFailures);
        lockoutWindowSeconds = Math.max(1L, lockoutWindowSeconds);
        lockoutBaseSeconds = Math.max(1L, lockoutBaseSeconds);
        lockoutMultiplier = Math.max(1, Math.min(10, lockoutMultiplier));
        lockoutMaxSeconds = Math.max(lockoutBaseSeconds, lockoutMaxSeconds);
        changePasswordMaxAttempts = Math.max(2, changePasswordMaxAttempts);
        changePasswordWindowSeconds = Math.max(1L, changePasswordWindowSeconds);
        changePasswordLockoutSeconds = Math.max(1L, changePasswordLockoutSeconds);
    }

    /** Mặc định cho chế độ DEMO / DEVELOPMENT: tắt mọi hành vi chặn tự động mới. */
    public static AuthHardeningConfig demoDefaults() {
        return new AuthHardeningConfig(
                false,
                false,
                DEFAULT_PASSWORD_HISTORY_SIZE,
                DEFAULT_PASSWORD_MAX_AGE_DAYS,
                false,
                DEFAULT_LOCKOUT_MAX_FAILURES,
                DEFAULT_LOCKOUT_WINDOW_SECONDS,
                DEFAULT_LOCKOUT_WINDOW_SECONDS,
                1,
                DEFAULT_LOCKOUT_WINDOW_SECONDS,
                DEFAULT_CHANGE_PASSWORD_MAX_ATTEMPTS,
                DEFAULT_CHANGE_PASSWORD_WINDOW_SECONDS,
                DEFAULT_CHANGE_PASSWORD_LOCKOUT_SECONDS,
                false
        );
    }

    /** Khuyến nghị cho PRODUCTION: bật đầy đủ chính sách mật khẩu, ép đổi mật khẩu và khóa lũy tiến. */
    public static AuthHardeningConfig productionDefaults() {
        return new AuthHardeningConfig(
                true,
                true,
                DEFAULT_PASSWORD_HISTORY_SIZE,
                DEFAULT_PASSWORD_MAX_AGE_DAYS,
                true,
                DEFAULT_LOCKOUT_MAX_FAILURES,
                DEFAULT_LOCKOUT_WINDOW_SECONDS,
                DEFAULT_LOCKOUT_BASE_SECONDS,
                DEFAULT_LOCKOUT_MULTIPLIER,
                DEFAULT_LOCKOUT_MAX_SECONDS,
                DEFAULT_CHANGE_PASSWORD_MAX_ATTEMPTS,
                DEFAULT_CHANGE_PASSWORD_WINDOW_SECONDS,
                DEFAULT_CHANGE_PASSWORD_LOCKOUT_SECONDS,
                true
        );
    }

    /** Đọc cấu hình từ system property (ưu tiên) và biến môi trường. */
    public static AuthHardeningConfig fromEnvironment() {
        String appEnv = read("app.env", "APP_ENV", "DEVELOPMENT").toUpperCase(Locale.ROOT);
        String mode = read("internship.mode", "INTERNSHIP_MODE", "demo").toLowerCase(Locale.ROOT);
        boolean isProduction = "PRODUCTION".equals(appEnv) || "PROD".equals(appEnv);
        boolean isDemo = "demo".equals(mode) || !isProduction;

        boolean masterDefault = parseBool("auth.hardening.enabled", "AUTH_HARDENING_ENABLED", !isDemo);
        boolean policyEnabled = parseBool("password.policy.enabled", "PASSWORD_POLICY_ENABLED", masterDefault);
        boolean forceChangeEnabled = parseBool("force.password.change.enabled", "FORCE_PASSWORD_CHANGE_ENABLED", masterDefault);
        boolean progressiveEnabled = parseBool("progressive.lockout.enabled", "PROGRESSIVE_LOCKOUT_ENABLED", masterDefault);

        int historySize = parseInt("password.history.size", "PASSWORD_HISTORY_SIZE", DEFAULT_PASSWORD_HISTORY_SIZE);
        int maxAgeDays = parseInt("password.max.age.days", "PASSWORD_MAX_AGE_DAYS", DEFAULT_PASSWORD_MAX_AGE_DAYS);
        int maxFailures = parseInt("lockout.max.failures", "LOCKOUT_MAX_FAILURES", DEFAULT_LOCKOUT_MAX_FAILURES);
        long windowSec = parseLong("lockout.window.seconds", "LOCKOUT_WINDOW_SECONDS", DEFAULT_LOCKOUT_WINDOW_SECONDS);
        long baseSec = parseLong("lockout.base.seconds", "LOCKOUT_BASE_SECONDS",
                progressiveEnabled ? DEFAULT_LOCKOUT_BASE_SECONDS : DEFAULT_LOCKOUT_WINDOW_SECONDS);
        int multiplier = parseInt("lockout.multiplier", "LOCKOUT_MULTIPLIER",
                progressiveEnabled ? DEFAULT_LOCKOUT_MULTIPLIER : 1);
        long maxSec = parseLong("lockout.max.seconds", "LOCKOUT_MAX_SECONDS",
                progressiveEnabled ? DEFAULT_LOCKOUT_MAX_SECONDS : Math.max(baseSec, DEFAULT_LOCKOUT_WINDOW_SECONDS));
        int changeMax = parseInt("change.password.max.attempts", "CHANGE_PASSWORD_MAX_ATTEMPTS",
                DEFAULT_CHANGE_PASSWORD_MAX_ATTEMPTS);
        long changeWin = parseLong("change.password.window.seconds", "CHANGE_PASSWORD_WINDOW_SECONDS",
                DEFAULT_CHANGE_PASSWORD_WINDOW_SECONDS);
        long changeLock = parseLong("change.password.lockout.seconds", "CHANGE_PASSWORD_LOCKOUT_SECONDS",
                DEFAULT_CHANGE_PASSWORD_LOCKOUT_SECONDS);

        return new AuthHardeningConfig(
                policyEnabled,
                forceChangeEnabled,
                historySize,
                maxAgeDays,
                progressiveEnabled,
                maxFailures,
                windowSec,
                baseSec,
                multiplier,
                maxSec,
                changeMax,
                changeWin,
                changeLock,
                isProduction
        );
    }

    public AuthHardeningConfig withPasswordMaxAgeDays(int days) {
        return new AuthHardeningConfig(
                passwordPolicyEnabled, forcePasswordChangeEnabled, passwordHistorySize, days,
                progressiveLockoutEnabled, lockoutMaxFailures, lockoutWindowSeconds, lockoutBaseSeconds,
                lockoutMultiplier, lockoutMaxSeconds, changePasswordMaxAttempts,
                changePasswordWindowSeconds, changePasswordLockoutSeconds, production
        );
    }

    private static String read(String propKey, String envKey, String fallback) {
        String p = System.getProperty(propKey);
        if (p != null && !p.isBlank()) return p.trim();
        String e = System.getenv(envKey);
        if (e != null && !e.isBlank()) return e.trim();
        return fallback;
    }

    private static boolean parseBool(String propKey, String envKey, boolean fallback) {
        String raw = read(propKey, envKey, "");
        if (raw.isEmpty()) return fallback;
        return Boolean.parseBoolean(raw);
    }

    private static int parseInt(String propKey, String envKey, int fallback) {
        String raw = read(propKey, envKey, "");
        if (raw.isEmpty()) return fallback;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String propKey, String envKey, long fallback) {
        String raw = read(propKey, envKey, "");
        if (raw.isEmpty()) return fallback;
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
