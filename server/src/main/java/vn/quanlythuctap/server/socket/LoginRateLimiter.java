package vn.quanlythuctap.server.socket;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe sliding-window anti-brute-force limiter for LOGIN attempts.
 * Locks strictly by (remoteIp + username) pair so one user's lock never blocks other users behind a shared NAT IP.
 * Does not trust X-Forwarded-For unless the direct peer IP is explicitly configured in trustedProxies.
 */
public final class LoginRateLimiter {
    private static final int MAX_ENTRIES = 5000;

    private static final class AttemptState {
        int failures;
        long windowStartMs;
        long lockedUntilMs;
    }

    private final int maxFailures;
    private final long windowMs;
    private final long lockoutMs;
    private final Map<String, AttemptState> states = new ConcurrentHashMap<>();

    public LoginRateLimiter() {
        this(5, 5 * 60 * 1000L, 5 * 60 * 1000L);
    }

    public LoginRateLimiter(int maxFailures, long windowMs, long lockoutMs) {
        this.maxFailures = Math.max(2, maxFailures);
        this.windowMs = Math.max(1000L, windowMs);
        this.lockoutMs = Math.max(1000L, lockoutMs);
    }

    public boolean isBlocked(String remoteIp, String username) {
        long now = System.currentTimeMillis();
        return isKeyBlocked(key(remoteIp, username), now);
    }

    public void recordFailure(String remoteIp, String username) {
        long now = System.currentTimeMillis();
        evictIfNeeded(now);
        increment(key(remoteIp, username), now, maxFailures);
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
        if (s != null && s.lockedUntilMs > System.currentTimeMillis()) {
            return Instant.ofEpochMilli(s.lockedUntilMs);
        }
        return null;
    }

    private boolean isKeyBlocked(String key, long now) {
        AttemptState s = states.get(key);
        if (s == null) return false;
        synchronized (s) {
            return s.lockedUntilMs > now;
        }
    }

    private void increment(String key, long now, int threshold) {
        AttemptState s = states.computeIfAbsent(key, k -> new AttemptState());
        synchronized (s) {
            if (s.lockedUntilMs > now) {
                return;
            }
            if (s.windowStartMs == 0 || (now - s.windowStartMs) > windowMs) {
                s.windowStartMs = now;
                s.failures = 0;
            }
            s.failures++;
            if (s.failures >= threshold) {
                s.lockedUntilMs = now + lockoutMs;
            }
        }
    }

    private void evictIfNeeded(long now) {
        if (states.size() < MAX_ENTRIES) return;
        states.entrySet().removeIf(e -> {
            AttemptState s = e.getValue();
            synchronized (s) {
                return s.lockedUntilMs <= now && (now - s.windowStartMs) > windowMs;
            }
        });
    }

    private static String key(String ip, String username) {
        String safeIp = ip == null ? "unknown" : ip.trim();
        String safeUser = username == null ? "" : username.trim().toLowerCase();
        return safeIp + "|" + safeUser;
    }

    private static String ipKey(String ip) {
        return "IP|" + (ip == null ? "unknown" : ip.trim());
    }
}
