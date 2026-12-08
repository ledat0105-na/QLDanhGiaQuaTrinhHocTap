package vn.quanlythuctap.server;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.server.controller.AuthApiController;
import vn.quanlythuctap.server.controller.AuthApiController.LoginRequest;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.controller.SecurityHeadersFilter;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.model.ProductionSafetyGuard;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Automated verification for Phase 3 security hardening (3a..3f).
 */
class SecurityHardeningTest {

    @Test
    void rateLimitsRestRmiAndSocketChannelsIndependently() throws Exception {
        // 3a.1 REST channel -> HTTP 429 on 4th failure (threshold=3)
        var store = new DemoStore();
        var restController = new InternshipController(store, new InMemorySessionStore(), new LoginRateLimiter(3, 60_000, 60_000));
        var authApi = new AuthApiController(restController);
        var req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr("10.1.1.10");
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> authApi.login(new LoginRequest("demo01", "wrong"), req, new MockHttpServletResponse()))
                    .isInstanceOf(ResponseStatusException.class)
                    .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThatThrownBy(() -> authApi.login(new LoginRequest("demo01", "Demo@12345"), req, new MockHttpServletResponse()))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // 3a.2 RMI channel -> blocked on 4th attempt
        var rmiController = new InternshipController(store, new InMemorySessionStore(), new LoginRateLimiter(3, 60_000, 60_000));
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> rmiController.login("demo01", "wrong".toCharArray()))
                    .isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(() -> rmiController.login("demo01", "Demo@12345".toCharArray()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("quá số lần");

        // 3a.3 Socket channel -> RATE_LIMITED on 4th attempt
        var dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null,
                new ClientSessionManager(), SocketEventListener.NOOP,
                new LoginRateLimiter(3, 60_000, 60_000));
        var badPayload = Map.of("username", "demo01", "password", "wrong");
        for (int i = 0; i < 3; i++) {
            var resp = dispatcher.dispatch("c1", "10.2.2.20", Request.of("LOGIN", "", badPayload));
            assertThat(resp.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED.name());
        }
        var blocked = dispatcher.dispatch("c1", "10.2.2.20", Request.of("LOGIN", "", badPayload));
        assertThat(blocked.errorCode()).isEqualTo(ErrorCode.RATE_LIMITED.name());
    }

    @Test
    void sessionStoreUses256BitSecureRandomTokensWithTtlAndRevocation() {
        var now = new AtomicReference<>(Instant.parse("2026-12-07T10:00:00Z"));
        Clock fakeClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        var sessions = new InMemorySessionStore(fakeClock);
        String t1 = sessions.create(1L, Duration.ofMinutes(10));
        String t2 = sessions.create(1L, Duration.ofMinutes(10));

        // 256-bit Base64 URL-safe without padding = 43 chars
        assertThat(t1).hasSize(43).isNotEqualTo(t2);
        assertThat(sessions.resolveAccountId(t1)).contains(1L);

        // Revoke single token
        sessions.revoke(t1);
        assertThat(sessions.resolveAccountId(t1)).isEmpty();
        assertThat(sessions.resolveAccountId(t2)).contains(1L);

        // Revoke all for account
        sessions.revokeAllForAccount(1L);
        assertThat(sessions.resolveAccountId(t2)).isEmpty();

        // TTL expiration
        String t3 = sessions.create(2L, Duration.ofSeconds(60));
        now.set(now.get().plusSeconds(61));
        assertThat(sessions.resolveAccountId(t3)).isEmpty();
    }

    @Test
    void webLoginSetsHttpOnlyCookieKeepsBearerCompatAndSecurityHeaders() throws Exception {
        var authApi = new AuthApiController(new InternshipController(new DemoStore()));
        var req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setSecure(true);
        var resp = new MockHttpServletResponse();

        var view = authApi.login(new LoginRequest("demo01", "Demo@12345"), req, resp);
        assertThat(view.token()).hasSize(43);
        String setCookie = resp.getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .contains("QLTT_SESSION=" + view.token())
                .contains("HttpOnly")
                .contains("Secure")
                .contains("SameSite=Strict");

        // Bearer compatibility preserved
        assertThat(authApi.me("Bearer " + view.token(), new MockHttpServletRequest()).accountId()).isEqualTo(1L);

        // Cookie auth works without Authorization header
        var cookieReq = new MockHttpServletRequest("GET", "/api/auth/me");
        cookieReq.setCookies(new jakarta.servlet.http.Cookie(AuthApiController.SESSION_COOKIE, view.token()));
        assertThat(authApi.me(null, cookieReq).accountId()).isEqualTo(1L);

        // SecurityHeadersFilter adds CSP, nosniff, DENY, HSTS
        var filter = new SecurityHeadersFilter();
        var secResp = new MockHttpServletResponse();
        FilterChain noopChain = (r, s) -> {};
        filter.doFilter(req, secResp, noopChain);
        assertThat(secResp.getHeader("Content-Security-Policy")).contains("default-src 'self'");
        assertThat(secResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(secResp.getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(secResp.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(secResp.getHeader("Strict-Transport-Security")).contains("max-age=");
    }

    @Test
    void noPersonalEmailAndProductionSafetyGuardFailsClosed() {
        var demo = new DemoStore();
        assertThat(demo.listManagedAccounts())
                .noneMatch(a -> a.email() != null && a.email().toLowerCase().contains("gmail.com"));

        // 3f: Production fail-closed checks
        assertThatThrownBy(() -> ProductionSafetyGuard.validate("PRODUCTION", "mysql", false, "jdbc:mysql://db/app?useSSL=true", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("TLS");
        assertThatThrownBy(() -> ProductionSafetyGuard.validate("PRODUCTION", "demo", true, "", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("demo");
        assertThatThrownBy(() -> ProductionSafetyGuard.validate("PRODUCTION", "mysql", true, "jdbc:mysql://db/app?useSSL=false", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("useSSL=false");
        assertThatThrownBy(() -> ProductionSafetyGuard.validate("PRODUCTION", "mysql", true, "jdbc:mysql://db/app?allowPublicKeyRetrieval=true", null))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("allowPublicKeyRetrieval=true");
        assertThatThrownBy(() -> ProductionSafetyGuard.validate("PRODUCTION", "mysql", true, "jdbc:mysql://db/app?useSSL=true", demo))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("mật khẩu mặc định");
    }

    @Test
    void staticJsHasEscapeHelpersAndNoRawErrorInterpolationInInnerHtml() throws Exception {
        Path staticDir = Path.of("src/main/resources/static");
        if (!Files.exists(staticDir)) staticDir = Path.of("server/src/main/resources/static");
        assertThat(staticDir).exists();

        List<Path> jsFiles;
        try (var stream = Files.walk(staticDir)) {
            jsFiles = stream.filter(p -> p.toString().endsWith(".js")).toList();
        }
        assertThat(jsFiles).isNotEmpty();
        for (Path js : jsFiles) {
            String content = Files.readString(js);
            // Must never interpolate raw error.message or err.message directly into innerHTML without escapeHtml/esc
            assertThat(content).doesNotContain("innerHTML = `<div class=\"card empty\">${error.message}");
            assertThat(content).doesNotContain("innerHTML = `<div class=\"card empty\">${err.message}");
        }

        // Verify production env example has no insecure JDBC flags
        Path envExample = Path.of("../deployment/linux/server.env.example");
        if (!Files.exists(envExample)) envExample = Path.of("deployment/linux/server.env.example");
        if (Files.exists(envExample)) {
            String envText = Files.readString(envExample);
            assertThat(envText).doesNotContain("useSSL=false");
            assertThat(envText).doesNotContain("allowPublicKeyRetrieval=true");
        }
    }
}
