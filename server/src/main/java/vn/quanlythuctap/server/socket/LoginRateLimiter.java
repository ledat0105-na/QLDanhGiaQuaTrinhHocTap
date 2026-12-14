package vn.quanlythuctap.server.socket;

import vn.quanlythuctap.server.model.AuthHardeningConfig;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe sliding-window anti-brute-force limiter for LOGIN attempts.
 * Locks strictly by (remoteIp + username) pair so an attacker from IP A never locks
 * a legitimate user signing in from IP B, and one user never blocks others behind a shared NAT IP.
 * Supports configurable progressive lockout escalation with ceiling and admin inspection/unlock.
 */
public final class LoginRateLimiter {
    private static final int MAX_ENTRIES = 5000;

    /** Safe admin view of an active lockout entry. */
    public record LockedEntry(
            String username,
            String remoteIp,
            int failures,
            int lockoutCount,
            String lockedUntil,
            long remainingSeconds
    ) {}

    private static final class AttemptState {
        final String remoteIp;
        final String username;
        int failures;
        long windowStartMs;
        long lockedUntilMs;
        int lockoutCount;

        AttemptState(String remoteIp, String username) {
            this.remoteIp = remoteIp;
            this.username = username;
        }
    }

    private final int maxFailures;
    private final long windowMs;
    private final long baseLockoutMs;
    private final int lockoutMultiplier;
    private final long maxLockoutMs;
    private final Clock clock;
    private final Map<String, AttemptState> states = new ConcurrentHashMap<>();

    public LoginRateLimiter() {
        this(5, 5 * 60 * 1000L, 5 * 60 * 1000L);
    }

    public LoginRateLimiter(int maxFailures, long windowMs, long lockoutMs) {
        this(maxFailures, windowMs, lockoutMs, 1, lockoutMs, Clock.systemUTC());
    }

    public LoginRateLimiter(
            int maxFailures,
            long windowMs,
            long baseLockoutMs,
            int lockoutMultiplier,
            long maxLockoutMs,
            Clock clock
    ) {
        this.maxFailures = Math.max(2, maxFailures);
        this.windowMs = Math.max(1000L, windowMs);
        this.baseLockoutMs = Math.max(1000L, baseLockoutMs);
        this.lockoutMultiplier = Math.max(1, Math.min(10, lockoutMultiplier));
        this.maxLockoutMs = Math.max(this.baseLockoutMs, maxLockoutMs);
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public static LoginRateLimiter fromConfig(AuthHardeningConfig config) {
        return fromConfig(config, Clock.systemUTC());
    }

    public static LoginRateLimiter fromConfig(AuthHardeningConfig config, Clock clock) {
        AuthHardeningConfig cfg = config == null ? AuthHardeningConfig.demoDefaults() : config;
        if (!cfg.progressiveLockoutEnabled()) {
            return new LoginRateLimiter(
                    cfg.lockoutMaxFailures(),
                    cfg.lockoutWindowSeconds() * 1000L,
                    cfg.lockoutWindowSeconds() * 1000L,
                    1,
                    cfg.lockoutWindowSeconds() * 1000L,
                    clock
            );
        }
        return new LoginRateLimiter(
                cfg.lockoutMaxFailures(),
                cfg.lockoutWindowSeconds() * 1000L,
                cfg.lockoutBaseSeconds() * 1000L,
                cfg.lockoutMultiplier(),
                cfg.lockoutMaxSeconds() * 1000L,
                clock
        );
    }

    public boolean isBlocked(String remoteIp, String username) {
        long now = clock.millis();
        return isKeyBlocked(key(remoteIp, username), now);
    }

    public void recordFailure(String remoteIp, String username) {
        long now = clock.millis();
        evictIfNeeded(now);
        String safeIp = normalizeIp(remoteIp);
        String safeUser = normalizeUsername(username);
        increment(key(safeIp, safeUser), safeIp, safeUser, now, maxFailures);
    }

    public static String resolveClientIp(String socketRemoteIp, String xForwardedFor, Set<String> trustedProxies) {
        String direct = (socketRemoteIp == null || socketRemoteIp.isBlank()) ? "unknown" : socketRemoteIp.trim();
        if (xForwardedFor == null || xForwardedFor.isBlank()
                || trustedProxies == null || !trustedProxies.contains(direct)) {
            return direct;
        }
        String first = xForwardedFor.split(",")[0].trim();
        return first.isEmpty() ? direct : first;
    }

    public void recordSuccess(String remoteIp, String username) {
        states.remove(key(remoteIp, username));
    }

    public Instant lockedUntil(String remoteIp, String username) {
        AttemptState s = states.get(key(remoteIp, username));
        if (s == null) return null;
        long now = clock.millis();
        synchronized (s) {
            if (s.lockedUntilMs > now) {
                return Instant.ofEpochMilli(s.lockedUntilMs);
            }
            return null;
        }
    }

    /** Trả về danh sách các cặp (tài khoản, IP) hiện đang bị khóa tạm thời. */
    public List<LockedEntry> listLocked() {
        long now = clock.millis();
        List<LockedEntry> result = new ArrayList<>();
        for (AttemptState s : states.values()) {
            synchronized (s) {
                if (s.lockedUntilMs > now) {
                    long remSec = Math.max(1L, (s.lockedUntilMs - now + 999L) / 1000L);
                    result.add(new LockedEntry(
                            s.username,
                            s.remoteIp,
                            s.failures,
                            s.lockoutCount,
                            Instant.ofEpochMilli(s.lockedUntilMs).toString(),
                            remSec
                    ));
                }
            }
        }
        result.sort(Comparator.comparingLong(LockedEntry::remainingSeconds).reversed()
                .thenComparing(LockedEntry::username));
        return List.copyOf(result);
    }

    /**
     * Mở khóa đăng nhập cho tài khoản. Nếu {@code remoteIp} rỗng thì mở khóa toàn bộ IP đang bị khóa của tài khoản đó.
     */
    public boolean unlock(String username, String remoteIp) {
        String safeUser = normalizeUsername(username);
        if (safeUser.isEmpty()) return false;
        if (remoteIp != null && !remoteIp.isBlank()) {
            return states.remove(key(remoteIp, safeUser)) != null;
        }
        boolean[] removed = {false};
        states.entrySet().removeIf(e -> {
            if (e.getValue().username.equals(safeUser)) {
                removed[0] = true;
                return true;
            }
            return false;
        });
        return removed[0];
    }

    private boolean isKeyBlocked(String key, long now) {
        AttemptState s = states.get(key);
        if (s == null) return false;
        synchronized (s) {
            return s.lockedUntilMs > now;
        }
    }

    private void increment(String key, String safeIp, String safeUser, long now, int threshold) {
        AttemptState s = states.computeIfAbsent(key, k -> new AttemptState(safeIp, safeUser));
        synchronized (s) {
            if (s.lockedUntilMs > now) {
                return;
            }
            if (s.lockedUntilMs > 0 && s.lockedUntilMs <= now) {
                // Sau khi hết hạn khóa cũ, bắt đầu cửa sổ đếm mới nhưng giữ lockoutCount để khóa lũy tiến
                long decayHorizon = Math.max(windowMs, maxLockoutMs * 2L);
                if ((now - s.lockedUntilMs) > decayHorizon) {
                    s.lockoutCount = 0;
                }
                s.lockedUntilMs = 0;
                s.windowStartMs = now;
                s.failures = 0;
            } else if (s.windowStartMs == 0 || (now - s.windowStartMs) > windowMs) {
                s.windowStartMs = now;
                s.failures = 0;
            }
            s.failures++;
            if (s.failures >= threshold) {
                s.lockoutCount++;
                long duration = computeLockoutMs(s.lockoutCount);
                s.lockedUntilMs = now + duration;
            }
        }
    }

    private long computeLockoutMs(int level) {
        long dur = baseLockoutMs;
        if (lockoutMultiplier > 1 && level > 1) {
            for (int i = 1; i < level; i++) {
                if (dur >= maxLockoutMs) return maxLockoutMs;
                if (dur > maxLockoutMs / lockoutMultiplier) return maxLockoutMs;
                dur = dur * lockoutMultiplier;
            }
        }
        return Math.min(dur, maxLockoutMs);
    }

    private void evictIfNeeded(long now) {
        if (states.size() < MAX_ENTRIES) return;
        long decayHorizon = Math.max(windowMs, maxLockoutMs * 2L);
        states.entrySet().removeIf(e -> {
            AttemptState s = e.getValue();
            synchronized (s) {
                return s.lockedUntilMs <= now && (now - s.windowStartMs) > decayHorizon;
            }
        });
    }

    private static String normalizeIp(String ip) {
        return (ip == null || ip.isBlank()) ? "unknown" : ip.trim();
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static String key(String ip, String username) {
        return normalizeIp(ip) + "|" + normalizeUsername(username);
    }
}
