package vn.quanlythuctap.server.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Abstraction for server-side session storage with TTL and explicit revocation.
 * Tokens are generated with 256-bit SecureRandom entropy and stored as SHA-256 hashes.
 */
public interface SessionStore {
    SecureRandom RANDOM = new SecureRandom();

    String create(long accountId, Duration ttl);

    Optional<Long> resolveAccountId(String token);

    void revoke(String token);

    void revokeAllForAccount(long accountId);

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
