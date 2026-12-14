package vn.quanlythuctap.server.socket;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bảo vệ chống tấn công dò mật khẩu phân tán (nhiều IP nhắm vào cùng một {@code username}):
 * <ul>
 *   <li><b>Không khóa cứng</b> tài khoản theo username đơn thuần để tránh kẻ tấn công làm gián đoạn người dùng thật.</li>
 *   <li>Khi một {@code username} bị đăng nhập sai nhiều lần từ nhiều IP khác nhau vượt ngưỡng trong cửa sổ trượt,
 *       tự động áp dụng <b>độ trễ lũy tiến có trần</b> và kích hoạt cờ cảnh báo audit log.</li>
 *   <li><b>Bảo vệ luồng &amp; semaphore BCrypt:</b> độ trễ chạy hoàn toàn <b>ngoài</b> semaphore BCrypt và bị chặn trần
 *       bởi giới hạn số yêu cầu đang chờ trễ đồng thời (toàn cục và theo từng username). Khi vượt giới hạn chờ trễ,
 *       từ chối gọn lập tức bằng {@code RATE_LIMITED} ("hệ thống đang bận") thay vì giữ luồng.</li>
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
    public static final int DEFAULT_MAX_CONCURRENT_DELAYS = 16;
    public static final int DEFAULT_MAX_CONCURRENT_DELAYS_PER_USER = 4;

    public record Config(
            boolean enabled,
            long windowSeconds,
            int minDistinctIps,
            int minTotalFailures,
            long baseDelayMs,
            int delayMultiplier,
            long maxDelayMs,
            int maxConcurrentDelays,
            int maxConcurrentDelaysPerUser
    ) {
        public Config {
            windowSeconds = Math.max(5L, windowSeconds);
            minDistinctIps = Math.max(2, minDistinctIps);
            minTotalFailures = Math.max(minDistinctIps, minTotalFailures);
            baseDelayMs = Math.max(10L, baseDelayMs);
            delayMultiplier = Math.max(1, Math.min(10, delayMultiplier));
            maxDelayMs = Math.max(baseDelayMs, maxDelayMs);
            maxConcurrentDelays = Math.max(1, maxConcurrentDelays);
            maxConcurrentDelaysPerUser = Math.max(1, Math.min(maxConcurrentDelays, maxConcurrentDelaysPerUser));
        }

        public Config(
                boolean enabled,
                long windowSeconds,
                int minDistinctIps,
                int minTotalFailures,
                long baseDelayMs,
                int delayMultiplier,
                long maxDelayMs
        ) {
            this(enabled, windowSeconds, minDistinctIps, minTotalFailures, baseDelayMs, delayMultiplier, maxDelayMs,
                    DEFAULT_MAX_CONCURRENT_DELAYS, DEFAULT_MAX_CONCURRENT_DELAYS_PER_USER);
        }

        public static Config disabled() {
            return new Config(false, DEFAULT_WINDOW_SECONDS, DEFAULT_MIN_DISTINCT_IPS,
                    DEFAULT_MIN_TOTAL_FAILURES, DEFAULT_BASE_DELAY_MS, DEFAULT_DELAY_MULTIPLIER, DEFAULT_MAX_DELAY_MS,
                    DEFAULT_MAX_CONCURRENT_DELAYS, DEFAULT_MAX_CONCURRENT_DELAYS_PER_USER);
        }

        public static Config productionDefaults() {
            return new Config(true, DEFAULT_WINDOW_SECONDS, DEFAULT_MIN_DISTINCT_IPS,
                    DEFAULT_MIN_TOTAL_FAILURES, DEFAULT_BASE_DELAY_MS, DEFAULT_DELAY_MULTIPLIER, DEFAULT_MAX_DELAY_MS,
                    DEFAULT_MAX_CONCURRENT_DELAYS, DEFAULT_MAX_CONCURRENT_DELAYS_PER_USER);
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
            int maxDelays = parseInt("global.username.max.concurrent.delays", "GLOBAL_USERNAME_MAX_CONCURRENT_DELAYS",
                    DEFAULT_MAX_CONCURRENT_DELAYS);
            int maxDelaysPerUser = parseInt("global.username.max.concurrent.delays.per.user",
                    "GLOBAL_USERNAME_MAX_CONCURRENT_DELAYS_PER_USER", DEFAULT_MAX_CONCURRENT_DELAYS_PER_USER);
            return new Config(enabled, windowSec, distinctIps, Math.max(distinctIps, minFailures),
                    baseDelay, mult, Math.max(baseDelay, maxDelay), maxDelays, maxDelaysPerUser);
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

    /** Lượt chờ trễ có giới hạn; luôn phải đóng trong khối try-with-resources trước khi vào BCrypt. */
    public static final class DelayLease implements AutoCloseable {
        private final Semaphore globalSlots;
        private final Semaphore userSlots;
        private final java.util.concurrent.atomic.AtomicInteger counter;
        private final AtomicBoolean released = new AtomicBoolean(false);

        private DelayLease(Semaphore globalSlots, Semaphore userSlots, java.util.concurrent.atomic.AtomicInteger counter) {
            this.globalSlots = globalSlots;
            this.userSlots = userSlots;
            this.counter = counter;
        }

        @Override
        public void close() {
            if (released.compareAndSet(false, true)) {
                counter.decrementAndGet();
                globalSlots.release();
                userSlots.release();
            }
        }
    }

    private record FailureHit(long atMs, String ip) {}

    private static final class UsernameWindow {
        final Deque<FailureHit> hits = new ArrayDeque<>();
        final Semaphore delaySlots;
        long lastAlertAtMs;
        long lastAlertDelayMs;

        UsernameWindow(int maxConcurrentPerUser) {
            this.delaySlots = new Semaphore(maxConcurrentPerUser, true);
        }
    }

    private final Config config;
    private final Clock clock;
    private final Semaphore globalDelaySlots;
    private final java.util.concurrent.atomic.AtomicInteger activeDelays = new java.util.concurrent.atomic.AtomicInteger(0);
    private final Map<String, UsernameWindow> windows = new ConcurrentHashMap<>();

    public DistributedUsernameGuard(Config config) {
        this(config, Clock.systemUTC());
    }

    public DistributedUsernameGuard(Config config, Clock clock) {
        this.config = config == null ? Config.disabled() : config;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.globalDelaySlots = new Semaphore(this.config.maxConcurrentDelays(), true);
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

    /** Số yêu cầu đang chờ trễ đồng thời hiện tại trên toàn server. */
    public int activeDelayCount() {
        return activeDelays.get();
    }

    /**
     * Cấp không-chặn (non-blocking) một lượt chờ trễ theo cả trần riêng cho username và trần toàn cục.
     * Trả về {@code null} ngay lập tức nếu vượt giới hạn để dispatcher từ chối gọn bằng "hệ thống đang bận".
     */
    public DelayLease tryAcquireDelaySlot(String username) {
        if (!config.enabled()) return null;
        String key = normalizeUser(username);
        if (key.isEmpty()) return null;
        UsernameWindow w = windows.computeIfAbsent(key, ignored -> new UsernameWindow(config.maxConcurrentDelaysPerUser()));
        if (!w.delaySlots.tryAcquire()) {
            return null;
        }
        if (!globalDelaySlots.tryAcquire()) {
            w.delaySlots.release();
            return null;
        }
        activeDelays.incrementAndGet();
        return new DelayLease(globalDelaySlots, w.delaySlots, activeDelays);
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
        UsernameWindow w = windows.computeIfAbsent(key, ignored -> new UsernameWindow(config.maxConcurrentDelaysPerUser()));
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
                return w.hits.isEmpty() && w.delaySlots.availablePermits() == config.maxConcurrentDelaysPerUser();
            }
        });
    }

    private static String normalizeUser(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
