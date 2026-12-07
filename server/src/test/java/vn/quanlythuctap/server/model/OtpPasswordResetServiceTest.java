package vn.quanlythuctap.server.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.BusinessException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OtpPasswordResetServiceTest {
    private DemoStore store;
    private AtomicReference<Instant> now;
    private OtpPasswordResetService service;

    @BeforeEach
    void setUp() {
        store = new DemoStore();
        now = new AtomicReference<>(Instant.parse("2026-12-07T08:00:00Z"));
        Clock fakeClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        service = new OtpPasswordResetService(store, fakeClock);
    }

    @Test
    void requestsSixDigitOtpAndRejectsExpiredAfter60Seconds() throws Exception {
        String registeredEmail = store.listManagedAccounts().stream()
                .filter(a -> a.username().equals("demo01"))
                .findFirst().orElseThrow().email();

        var req = service.requestOtp("demo01", registeredEmail);
        assertThat(req.sent()).isTrue();
        assertThat(req.expiresInSeconds()).isEqualTo(60);
        assertThat(req.devOtp()).matches("\\d{6}");

        // Advance 61 seconds -> expired
        now.set(now.get().plusSeconds(61));
        assertThatThrownBy(() -> service.verifyOtp("demo01", req.devOtp()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("hết hạn");
    }

    @Test
    void enforcesNeutralResponseRateLimitAndMaxFiveWrongAttempts() throws Exception {
        String registeredEmail = store.findManagedAccountByUsername("demo01").orElseThrow().email();

        // Wrong case / unknown username returns neutral message (no enumeration) and no devOtp
        var neutral = service.requestOtp("Demo01", registeredEmail);
        assertThat(neutral.sent()).isTrue();
        assertThat(neutral.message()).isEqualTo(OtpPasswordResetService.NEUTRAL_MESSAGE);
        assertThat(neutral.devOtp()).isNull();

        // Cooldown rate limit blocks immediate re-request within 30s
        assertThatThrownBy(() -> service.requestOtp("Demo01", registeredEmail))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("30 giây");

        now.set(now.get().plusSeconds(31));
        var req = service.requestOtp("demo01", registeredEmail);
        assertThat(req.message()).isEqualTo(OtpPasswordResetService.NEUTRAL_MESSAGE);
        assertThat(req.devOtp()).matches("\\d{6}");
        String wrongOtp = req.devOtp().equals("000000") ? "111111" : "000000";

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> service.verifyOtp("demo01", wrongOtp))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("không chính xác");
        }
        assertThatThrownBy(() -> service.verifyOtp("demo01", wrongOtp))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("5 lần");

        // Even the real OTP is now invalidated
        assertThatThrownBy(() -> service.verifyOtp("demo01", req.devOtp()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void resetsPasswordAndInvalidatesResetTokenAfterSingleUse() throws Exception {
        String registeredEmail = store.listManagedAccounts().stream()
                .filter(a -> a.username().equals("demo01"))
                .findFirst().orElseThrow().email();

        var req = service.requestOtp("demo01", registeredEmail);
        // Valid at exact 60s mark
        now.set(now.get().plusSeconds(60));
        var verified = service.verifyOtp("demo01", req.devOtp());
        assertThat(verified.verified()).isTrue();
        assertThat(verified.resetToken()).isNotBlank();

        service.resetPassword("demo01", verified.resetToken(), "StrongPass1".toCharArray());

        var updated = store.byUsername("demo01");
        assertThat(Passwords.matches("StrongPass1".toCharArray(), updated.hash())).isTrue();
        assertThat(Passwords.matches("Demo@12345".toCharArray(), updated.hash())).isFalse();

        // Single-use token rejected on reuse
        assertThatThrownBy(() -> service.resetPassword("demo01", verified.resetToken(), "AnotherPass2".toCharArray()))
                .isInstanceOf(BusinessException.class);
    }
}
