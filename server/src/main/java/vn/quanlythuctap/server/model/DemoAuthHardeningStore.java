package vn.quanlythuctap.server.model;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/** Cài đặt bộ nhớ (thread-safe) của {@link AuthHardeningStore} cho chế độ DEMO và unit test. */
public final class DemoAuthHardeningStore implements AuthHardeningStore {
    private static final class MutableState {
        boolean mustChangePassword;
        Instant passwordChangedAt;
        Instant lastLoginAt;
        String lastLoginIp = "";
        int failedSinceLastLogin;
        final Deque<String> passwordHistory = new ArrayDeque<>();
    }

    private final ConcurrentHashMap<Long, MutableState> states = new ConcurrentHashMap<>();

    @Override
    public AccountSecurityState getState(long accountId) {
        MutableState s = states.get(accountId);
        if (s == null) return AccountSecurityState.initial(accountId);
        synchronized (s) {
            return new AccountSecurityState(
                    accountId,
                    s.mustChangePassword,
                    s.passwordChangedAt,
                    s.lastLoginAt,
                    s.lastLoginIp,
                    s.failedSinceLastLogin
            );
        }
    }

    @Override
    public void setMustChangePassword(long accountId, boolean mustChange) {
        MutableState s = stateOf(accountId);
        synchronized (s) {
            s.mustChangePassword = mustChange;
        }
    }

    @Override
    public List<String> recentPasswordHashes(long accountId, int limit) {
        if (limit <= 0) return List.of();
        MutableState s = states.get(accountId);
        if (s == null) return List.of();
        synchronized (s) {
            List<String> out = new ArrayList<>(Math.min(limit, s.passwordHistory.size()));
            for (String hash : s.passwordHistory) {
                if (out.size() >= limit) break;
                out.add(hash);
            }
            return List.copyOf(out);
        }
    }

    @Override
    public void recordPasswordChange(
            long accountId,
            String previousPasswordHash,
            String newPasswordHash,
            boolean mustChangeAfter,
            Instant changedAt,
            int maxHistory
    ) {
        MutableState s = stateOf(accountId);
        synchronized (s) {
            if (maxHistory > 0 && previousPasswordHash != null && !previousPasswordHash.isBlank()) {
                s.passwordHistory.addFirst(previousPasswordHash);
                while (s.passwordHistory.size() > maxHistory) {
                    s.passwordHistory.removeLast();
                }
            }
            s.mustChangePassword = mustChangeAfter;
            s.passwordChangedAt = changedAt == null ? Instant.now() : changedAt;
        }
    }

    @Override
    public void recordLoginFailure(long accountId) {
        if (accountId <= 0) return;
        MutableState s = stateOf(accountId);
        synchronized (s) {
            s.failedSinceLastLogin++;
        }
    }

    @Override
    public LoginInfoSnapshot recordLoginSuccess(long accountId, String remoteIp, Instant loginAt) {
        MutableState s = stateOf(accountId);
        synchronized (s) {
            LoginInfoSnapshot previous = new LoginInfoSnapshot(
                    s.lastLoginAt == null ? "" : s.lastLoginAt.toString(),
                    s.lastLoginIp == null ? "" : s.lastLoginIp,
                    s.failedSinceLastLogin
            );
            s.lastLoginAt = loginAt == null ? Instant.now() : loginAt;
            s.lastLoginIp = safeIp(remoteIp);
            s.failedSinceLastLogin = 0;
            return previous;
        }
    }

    /** Tiện ích phục vụ test tuổi mật khẩu (PASSWORD_MAX_AGE_DAYS). */
    public void setPasswordChangedAtForTest(long accountId, Instant changedAt) {
        MutableState s = stateOf(accountId);
        synchronized (s) {
            s.passwordChangedAt = changedAt;
        }
    }

    private MutableState stateOf(long accountId) {
        return states.computeIfAbsent(accountId, ignored -> new MutableState());
    }

    private static String safeIp(String ip) {
        if (ip == null) return "";
        String trimmed = ip.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
