package vn.quanlythuctap.server.model;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Thread-safe in-memory SessionStore with TTL and revocation (Demo / dev mode). */
public final class InMemorySessionStore implements SessionStore {
    private record Entry(long accountId, Instant expiresAt, boolean revoked) {}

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
        entries.put(SessionStore.hashToken(token), new Entry(accountId, now.plus(ttl), false));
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
}
