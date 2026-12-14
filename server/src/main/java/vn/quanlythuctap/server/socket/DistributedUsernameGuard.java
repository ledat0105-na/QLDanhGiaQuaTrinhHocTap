package vn.quanlythuctap.server.socket;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bảo vệ chống tấn công dò mật khẩu phân tán (nhiều IP nhắm vào cùng một {@code username}):
 * <ul>
 *   <li><b>Không khóa cứng</b> tài khoản theo username đơn thuần để tránh kẻ tấn công làm gián đoạn người dùng thật.</li>
 *   <li>Khi một {@code username} bị đăng nhập sai nhiều lần từ nhiều IP khác nhau vượt ngưỡng trong cửa sổ trượt,
 *       tự động áp dụng <b>độ trễ lũy tiến có trần</b> và kích hoạt cờ cảnh báo audit log.</li>
 *   <li>Áp dụng hoàn toàn đồng nhất cho cả username tồn tại và không tồn tại để <b>không làm lộ tài khoản tồn tại</b>.</li>
 * </ul>
 */
public final class DistributedUsernameGuard {
    private static final int MAX_TRACKED_USERNAMES = 5000;
    private static final int MAX_HITS_PER_USERNAME = 256;
    private static final long ALERT_COOLDOWN_MS = 30_000L;

    public static final long DEFAULT_WINDOW_SECONDS = 300L;
    public static final int DEFAULT_MIN_DISTINCT_IPS = 3;
    public static final int DEFAULT_MIN_TOTAL_FAILURES = 6;
    public static final long DEFAULT_BASE_DELAY_MS = 500L;
    public static final int DEFAULT_DELAY_MULTIPLIER = 2;
    public static final long DEFAULT_MAX_DELAY_MS = 5_000L;

    public record Config(
            boolean enabled,
            long windowSeconds,
            int minDistinctIps,
            int minTotalFailures,
            long baseDelayMs,
            int delayMultiplier,
            long maxDelayMs
    ) {
        public Config {
            windowSeconds = Math.max(5L, windowSeconds);
            minDistinctIps = Math.max(2, minDistinctIps);
            minTotalFailures = Math.max(minDistinctIps, minTotalFailures);
            baseDelayMs = Math.max(10L, baseDelayMs);
            delayMultiplier = Math.max(1, Math.min(10, delayMultiplier));
            maxDelayMs = Math.max(baseDelayMs, maxDelayMs);
        }

        public static Config disabled() {
            return new Config(false, DEFAULT_WINDOW_SECONDS, DEFAULT_MIN_DISTINCT_IPS,
                    DEFAULT_MIN_TOTAL_FAILURES, DEFAULT_BASE_DELAY_MS, DEFAULT_DELAY_MULTIPLIER, DEFAULT_MAX_DELAY_MS);
        }

        public static Config productionDefaults() {
            return new Config(true, DEFAULT_WINDOW_SECONDS, DEFAULT_MIN_DISTINCT_IPS,
                    DEFAULT_MIN_TOTAL_FAILURES, DEFAULT_BASE_DELAY_MS, DEFAULT_DELAY_MULTIPLIER, DEFAULT_MAX_DELAY_MS);
        }

        public static Config fromEnvironment() {
            String appEnv = read("app.env", "APP_ENV", "DEVELOPMENT").toUpperCase(Locale.ROOT);
            String mode = read("internship.mode", "INTERNSHIP_MODE", "demo").toLowerCase(Locale.ROOT);
            boolean isProd = ("PRODUCTION".equals(appEnv) || "PROD".equals(appEnv)) && !"demo".equals(mode);
            boolean enabled = parseBool("global.username.slowdown.enabled", "GLOBAL_USERNAME_SLOWDOWN_ENABLED", isProd);
            long windowSec = parseLong("global.username.window.seconds", "GLOBAL_USERNAME_WINDOW_SECONDS", DEFAULT_WINDOW_SECONDS);
            int distinctIps = parseInt("global.username.distinct.ips", "GLOBAL_USERNAME_DISTINCT_IPS", DEFAULT_MIN_DISTINCT_IPS);
            int minFailures = parseInt("global.username.failures.threshold", "GLOBAL_USERNAME_FAILURES_THRESHOLD", DEFAULT_MIN_TOTAL_FAILURES);
            long baseDelay = parseLong("global.username.base.delay.ms", "GLOBAL_USERNAME_BASE_DELAY_MS", DEFAULT_BASE_DELAY_MS);
            int mult = parseInt("global.username.delay.multiplier", "GLOBAL_USERNAME_DELAY_MULTIPLIER", DEFAULT_DELAY_MULTIPLIER);
            long maxDelay = parseLong("global.username.max.delay.ms", "GLOBAL_USERNAME_MAX_DELAY_MS", DEFAULT_MAX_DELAY_MS);
            return new Config(enabled, windowSec, distinctIps, Math.max(distinctIps, minFailures),
                    baseDelay, mult, Math.max(baseDelay, maxDelay));
        }

        private static String read(String prop, String env, String fallback) {
            String p = System.getProperty(prop);
            if (p != null && !p.isBlank()) return p.trim();
            String e = System.getenv(env);
            if (e != null && !e.isBlank()) return e.trim();
            return fallback;
        }

        private static boolean parseBool(String prop, String env, boolean fallback) {
            String v = read(prop, env, "");
            return v.isEmpty() ? fallback : Boolean.parseBoolean(v);
        }

        private static int parseInt(String prop, String env, int fallback) {
            String v = read(prop, env, "");
            if (v.isEmpty()) return fallback;
            try { return Integer.parseInt(v); } catch (NumberFormatException e) { return fallback; }
        }

        private static long parseLong(String prop, String env, long fallback) {
            String v = read(prop, env, "");
            if (v.isEmpty()) return fallback;
            try { return Long.parseLong(v); } catch (NumberFormatException e) { return fallback; }
        }
    }

    public record Evaluation(
            boolean active,
            int distinctIps,
            int totalFailures,
            long delayMs,
            boolean shouldAlert
    ) {
        public static Evaluation inactive() {
            return new Evaluation(false, 0, 0, 0L, false);
        }
    }

    private record FailureHit(long atMs, String ip) {}

    private static final class UsernameWindow {
        final Deque<FailureHit> hits = new ArrayDeque<>();
        long lastAlertAtMs;
        long lastAlertDelayMs;
    }

    private final Config config;
    private final Clock clock;
    private final Map<String, UsernameWindow> windows = new ConcurrentHashMap<>();

    public DistributedUsernameGuard(Config config) {
        this(config, Clock.systemUTC());
    }

    public DistributedUsernameGuard(Config config, Clock clock) {
        this.config = config == null ? Config.disabled() : config;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public static DistributedUsernameGuard disabled() {
        return new DistributedUsernameGuard(Config.disabled());
    }

    public static DistributedUsernameGuard fromEnvironment() {
        return new DistributedUsernameGuard(Config.fromEnvironment());
    }

    public Config config() {
        return config;
    }

    /** Đánh giá độ trễ làm chậm trước khi xác thực; không bao giờ khóa cứng username. */
    public Evaluation evaluateBeforeLogin(String username) {
        if (!config.enabled()) return Evaluation.inactive();
        String key = normalizeUser(username);
        if (key.isEmpty()) return Evaluation.inactive();
        UsernameWindow w = windows.get(key);
        if (w == null) return Evaluation.inactive();
        long now = clock.millis();
        synchronized (w) {
            prune(w, now);
            return compute(w, now, false);
        }
    }

    /** Ghi nhận một lần đăng nhập sai từ {@code remoteIp} cho {@code username} (tồn tại hay không đều như nhau). */
    public Evaluation recordFailure(String remoteIp, String username) {
        if (!config.enabled()) return Evaluation.inactive();
        String key = normalizeUser(username);
        if (key.isEmpty()) return Evaluation.inactive();
        long now = clock.millis();
        evictIfNeeded(now);
        String ip = (remoteIp == null || remoteIp.isBlank()) ? "unknown" : remoteIp.trim();
        UsernameWindow w = windows.computeIfAbsent(key, ignored -> new UsernameWindow());
        synchronized (w) {
            prune(w, now);
            w.hits.addLast(new FailureHit(now, ip));
            while (w.hits.size() > MAX_HITS_PER_USERNAME) {
                w.hits.pollFirst();
            }
            return compute(w, now, true);
        }
    }

    private Evaluation compute(UsernameWindow w, long now, boolean allowAlert) {
        int total = w.hits.size();
        if (total < config.minTotalFailures()) {
            return new Evaluation(false, countDistinctIps(w), total, 0L, false);
        }
        int distinct = countDistinctIps(w);
        if (distinct < config.minDistinctIps()) {
            return new Evaluation(false, distinct, total, 0L, false);
        }
        int excess = total - config.minTotalFailures();
        int level = excess / Math.max(1, config.minDistinctIps());
        long delay = computeDelayMs(level);
        boolean shouldAlert = false;
        if (allowAlert && (w.lastAlertAtMs == 0L
                || delay > w.lastAlertDelayMs
                || (now - w.lastAlertAtMs) >= ALERT_COOLDOWN_MS)) {
            w.lastAlertAtMs = now;
            w.lastAlertDelayMs = delay;
            shouldAlert = true;
        }
        return new Evaluation(true, distinct, total, delay, shouldAlert);
    }

    private long computeDelayMs(int level) {
        long delay = config.baseDelayMs();
        int mult = config.delayMultiplier();
        if (mult > 1 && level > 0) {
            for (int i = 0; i < level; i++) {
                if (delay >= config.maxDelayMs()) return config.maxDelayMs();
                if (delay > config.maxDelayMs() / mult) return config.maxDelayMs();
                delay = delay * mult;
            }
        }
        return Math.min(delay, config.maxDelayMs());
    }

    private void prune(UsernameWindow w, long now) {
        long cutoff = now - (config.windowSeconds() * 1000L);
        while (!w.hits.isEmpty() && w.hits.peekFirst().atMs() < cutoff) {
            w.hits.pollFirst();
        }
        if (w.hits.isEmpty()) {
            w.lastAlertAtMs = 0L;
            w.lastAlertDelayMs = 0L;
        }
    }

    private static int countDistinctIps(UsernameWindow w) {
        Set<String> ips = new HashSet<>();
        for (FailureHit hit : w.hits) {
            ips.add(hit.ip());
        }
        return ips.size();
    }

    private void evictIfNeeded(long now) {
        if (windows.size() < MAX_TRACKED_USERNAMES) return;
        windows.entrySet().removeIf(e -> {
            UsernameWindow w = e.getValue();
            synchronized (w) {
                prune(w, now);
                return w.hits.isEmpty();
            }
        });
    }

    private static String normalizeUser(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
