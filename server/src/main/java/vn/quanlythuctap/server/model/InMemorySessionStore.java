package vn.quanlythuctap.server.model;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe in-memory SessionStore with TTL and revocation (Demo / dev mode). */
public final class InMemorySessionStore implements SessionStore {
    private record Entry(long accountId, Instant createdAt, Instant expiresAt, boolean revoked) {}

    private final Clock clock;
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    public InMemorySessionStore() {
        this(Clock.systemUTC());
    }

    public InMemorySessionStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String create(long accountId, Duration ttl) {
        Instant now = clock.instant();
        entries.entrySet().removeIf(e -> e.getValue().revoked() || !e.getValue().expiresAt().isAfter(now));
        String token = SessionStore.generateToken256();
        entries.put(SessionStore.hashToken(token), new Entry(accountId, now, now.plus(ttl), false));
        return token;
    }

    @Override
    public Optional<Long> resolveAccountId(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        String hash = SessionStore.hashToken(token.trim());
        Entry entry = entries.get(hash);
        if (entry == null) return Optional.empty();
        if (entry.revoked() || !entry.expiresAt().isAfter(clock.instant())) {
            entries.remove(hash, entry);
            return Optional.empty();
        }
        return Optional.of(entry.accountId());
    }

    @Override
    public void revoke(String token) {
        if (token == null || token.isBlank()) return;
        entries.remove(SessionStore.hashToken(token.trim()));
    }

    @Override
    public void revokeAllForAccount(long accountId) {
        entries.entrySet().removeIf(e -> e.getValue().accountId() == accountId);
    }

    @Override
    public void revokeOtherSessions(long accountId, String keepRawToken) {
        String keepHash = (keepRawToken == null || keepRawToken.isBlank())
                ? ""
                : SessionStore.hashToken(keepRawToken.trim());
        entries.entrySet().removeIf(e -> e.getValue().accountId() == accountId && !e.getKey().equals(keepHash));
    }

    @Override
    public List<SessionInfo> listActiveSessions(long accountId, String currentToken) {
        Instant now = clock.instant();
        String currentHash = (currentToken == null || currentToken.isBlank())
                ? ""
                : SessionStore.hashToken(currentToken.trim());
        entries.entrySet().removeIf(e -> e.getValue().revoked() || !e.getValue().expiresAt().isAfter(now));
        return entries.entrySet().stream()
                .filter(e -> e.getValue().accountId() == accountId)
                .sorted(Comparator.comparing((java.util.Map.Entry<String, Entry> e) -> e.getValue().createdAt()).reversed())
                .map(e -> new SessionInfo(
                        SessionStore.shortSessionId(e.getKey()),
                        e.getValue().accountId(),
                        e.getValue().createdAt().toString(),
                        e.getValue().expiresAt().toString(),
                        e.getKey().equals(currentHash)
                ))
                .toList();
    }

    @Override
    public boolean revokeBySessionId(long accountId, String sessionIdPrefix) {
        if (!SessionStore.isValidSessionIdPrefix(sessionIdPrefix)) return false;
        String prefix = sessionIdPrefix.trim().toLowerCase(Locale.ROOT);
        boolean[] removed = {false};
        entries.entrySet().removeIf(e -> {
            if (e.getValue().accountId() == accountId && e.getKey().startsWith(prefix)) {
                removed[0] = true;
                return true;
            }
            return false;
        });
        return removed[0];
    }
}
