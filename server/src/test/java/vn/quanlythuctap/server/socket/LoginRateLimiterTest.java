package vn.quanlythuctap.server.socket;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginRateLimiterTest {

    @Test
    void blocksUsernameAfterMaxFailuresAndResetsOnSuccess() {
        var limiter = new LoginRateLimiter(3, 60_000L, 60_000L);

        assertThat(limiter.isBlocked("127.0.0.1", "demo01")).isFalse();
        limiter.recordFailure("127.0.0.1", "demo01");
        limiter.recordFailure("127.0.0.1", "demo01");
        assertThat(limiter.isBlocked("127.0.0.1", "demo01")).isFalse();

        limiter.recordFailure("127.0.0.1", "demo01");
        assertThat(limiter.isBlocked("127.0.0.1", "demo01")).isTrue();
        assertThat(limiter.lockedUntil("127.0.0.1", "demo01")).isNotNull();

        // Other user on same IP is not blocked yet
        assertThat(limiter.isBlocked("127.0.0.1", "demo02")).isFalse();

        // Success clears user lock
        limiter.recordSuccess("127.0.0.1", "demo01");
        assertThat(limiter.isBlocked("127.0.0.1", "demo01")).isFalse();
    }

    @Test
    void blocksEntireIpAfterAggregateFailureThreshold() {
        var limiter = new LoginRateLimiter(2, 60_000L, 60_000L);
        // IP threshold is maxFailures * 3 = 6
        for (int i = 1; i <= 6; i++) {
            limiter.recordFailure("10.0.0.5", "user" + i);
        }
        assertThat(limiter.isBlocked("10.0.0.5", "freshUser")).isTrue();
        assertThat(limiter.isBlocked("10.0.0.6", "freshUser")).isFalse();
    }
}
