package vn.quanlythuctap.server.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * Abstraction for server-side session storage with TTL and explicit revocation.
 * Tokens are generated with 256-bit SecureRandom entropy and stored as SHA-256 hashes.
 */
public interface SessionStore {
    SecureRandom RANDOM = new SecureRandom();

    /** Safe metadata for UI/admin session management. Never contains raw token or full hash. */
    record SessionInfo(String sessionId, long accountId, String createdAt, String expiresAt, boolean current) {}

    String create(long accountId, Duration ttl);

    Optional<Long> resolveAccountId(String token);

    void revoke(String token);

    void revokeAllForAccount(long accountId);

    default void revokeOtherSessions(long accountId, String keepRawToken) {
        revokeAllForAccount(accountId);
    }

    default List<SessionInfo> listActiveSessions(long accountId, String currentToken) {
        return List.of();
    }

    default boolean revokeBySessionId(long accountId, String sessionIdPrefix) {
        return false;
    }

    static String shortSessionId(String tokenHash) {
        if (tokenHash == null || tokenHash.length() < 12) return "";
        return tokenHash.substring(0, 12);
    }

    static boolean isValidSessionIdPrefix(String prefix) {
        if (prefix == null) return false;
        String p = prefix.trim();
        if (p.length() < 8 || p.length() > 16) return false;
        for (int i = 0; i < p.length(); i++) {
            char c = p.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!hex) return false;
        }
        return true;
    }

    static String generateToken256() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hashToken(String token) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
