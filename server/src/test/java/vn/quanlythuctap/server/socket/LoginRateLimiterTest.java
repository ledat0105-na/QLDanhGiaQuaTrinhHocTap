package vn.quanlythuctap.server.socket;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class LoginRateLimiterTest {

    @Test
    void blocksUsernameIpPairWithoutLockingOtherUsersOnSameIp() {
        var limiter = new LoginRateLimiter(3, 60_000L, 60_000L);

        for (int i = 0; i < 10; i++) {
            limiter.recordFailure("10.0.0.5", "demo01");
        }
        assertThat(limiter.isBlocked("10.0.0.5", "demo01")).isTrue();
        assertThat(limiter.lockedUntil("10.0.0.5", "demo01")).isNotNull();

        // Another user behind the same shared NAT IP is NOT blocked
        assertThat(limiter.isBlocked("10.0.0.5", "demo02")).isFalse();
        // Same username from a different IP is NOT blocked
        assertThat(limiter.isBlocked("10.0.0.6", "demo01")).isFalse();

        // Success clears user lock
        limiter.recordSuccess("10.0.0.5", "demo01");
        assertThat(limiter.isBlocked("10.0.0.5", "demo01")).isFalse();
    }

    @Test
    void ignoresXForwardedForUnlessDirectPeerIsTrustedProxy() {
        // Default: untrusted peer -> ignore spoofed X-Forwarded-For
        assertThat(LoginRateLimiter.resolveClientIp("203.0.113.9", "1.2.3.4", Set.of()))
                .isEqualTo("203.0.113.9");
        assertThat(LoginRateLimiter.resolveClientIp("203.0.113.9", "1.2.3.4", Set.of("127.0.0.1")))
                .isEqualTo("203.0.113.9");

        // Trusted proxy peer -> use leftmost client IP
        assertThat(LoginRateLimiter.resolveClientIp("127.0.0.1", "198.51.100.7, 127.0.0.1", Set.of("127.0.0.1")))
                .isEqualTo("198.51.100.7");
    }
}
