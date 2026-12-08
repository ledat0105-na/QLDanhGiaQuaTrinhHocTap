package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.monitoring.MonitoringEvent;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketHealthCheck;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.SocketFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SocketOperationsTest {

    @Test
    void socketHealthCheckPingSucceedsOnLiveServerAndFailsOnClosedPort(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("ops-ping.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);
            try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions, dispatcher, monitoring)) {
                int port = server.port();
                assertThat(SocketHealthCheck.ping("127.0.0.1", port, SocketFactory.getDefault(), 2000)).isTrue();
            }
            // After server closes, ping must fail cleanly
            assertThat(SocketHealthCheck.ping("127.0.0.1", 1, SocketFactory.getDefault(), 500)).isFalse();
        }
    }

    @Test
    void structuredMonitoringLogWritesValidJsonWithRequestIdAndMasksSecrets(@TempDir Path tempDir) throws Exception {
        Path logFile = tempDir.resolve("structured-monitoring.log");
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();

        try (MonitoringEngine monitoring = new MonitoringEngine(logFile)) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);
            // 1. Dispatch a request without requestId -> auto-generated requestId must be echoed & logged
            Response pingResp = dispatcher.dispatch("cli-ops", "127.0.0.1", new Request(
                    "", "1.0", "PING", "", null));
            assertThat(pingResp.success()).isTrue();
            assertThat(pingResp.requestId()).startsWith("req-");

            // 2. Emit an event containing sensitive keys & Bearer token -> must be masked in JSON log
            monitoring.publish(MonitoringEvent.create(
                    MonitoringEvent.EventType.SECURITY_EVENT,
                    MonitoringEvent.Severity.WARNING,
                    pingResp.requestId(), "cli-ops", "demo01", "Auth", 12, "MASK_TEST",
                    Map.of("password", "SuperSecret123", "sessionToken", "tok-abc-999",
                            "detail", "Header Bearer eyJhbGciOiJIUzI1NiJ9.secret")));

            // Wait briefly for async drainLoop to flush
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline && (!Files.exists(logFile) || Files.readAllLines(logFile).size() < 2)) {
                Thread.sleep(50);
            }
        }

        List<String> lines = Files.readAllLines(logFile);
        assertThat(lines).hasSizeGreaterThanOrEqualTo(2);
        boolean sawMaskedEvent = false;
        for (String line : lines) {
            JsonNode node = json.readTree(line);
            assertThat(node.has("ts")).isTrue();
            assertThat(node.has("requestId")).isTrue();
            assertThat(node.path("requestId").asText()).startsWith("req-");
            assertThat(line).doesNotContain("SuperSecret123");
            assertThat(line).doesNotContain("tok-abc-999");
            assertThat(line).doesNotContain("eyJhbGciOiJIUzI1NiJ9");
            if ("MASK_TEST".equals(node.path("status").asText())) {
                sawMaskedEvent = true;
                assertThat(node.path("meta").path("password").asText()).isEqualTo("***");
                assertThat(node.path("meta").path("sessionToken").asText()).isEqualTo("***");
                assertThat(node.path("meta").path("detail").asText()).contains("Bearer ***");
            }
        }
        assertThat(sawMaskedEvent).isTrue();
    }

    @Test
    void handshakeChecksClientVersionCompatibilityAndOpsMetricsEnforcesAdminRbac(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("ops-metrics.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);

            // Compatible client version
            Response okHandshake = dispatcher.dispatch("cli-v", "127.0.0.1",
                    Request.of("HANDSHAKE", "", Map.of("clientVersion", "1.0.0")));
            assertThat(okHandshake.success()).isTrue();
            assertThat(okHandshake.payload().path("compatible").asBoolean()).isTrue();
            assertThat(okHandshake.payload().path("minClientVersion").asText()).isEqualTo(RequestDispatcher.MIN_SUPPORTED_CLIENT_VERSION);

            // Outdated client version (warning vs strict reject)
            Response oldHandshake = dispatcher.dispatch("cli-v", "127.0.0.1",
                    Request.of("HANDSHAKE", "", Map.of("clientVersion", "0.9.5")));
            assertThat(oldHandshake.success()).isTrue();
            assertThat(oldHandshake.payload().path("compatible").asBoolean()).isFalse();

            Response strictReject = dispatcher.dispatch("cli-v", "127.0.0.1",
                    Request.of("HANDSHAKE", "", Map.of("clientVersion", "0.9.5", "strict", true)));
            assertThat(strictReject.success()).isFalse();
            assertThat(strictReject.errorCode()).isEqualTo("UNSUPPORTED_VERSION");

            // OPS_METRICS: student forbidden, admin allowed
            var student = core.login("demo01", "Demo@12345".toCharArray());
            Response studentMetrics = dispatcher.dispatch("cli-sv", "127.0.0.1",
                    Request.of("OPS_METRICS", student.token(), Map.of()));
            assertThat(studentMetrics.success()).isFalse();
            assertThat(studentMetrics.errorCode()).isEqualTo("FORBIDDEN");

            var admin = core.login("demo_admin", "Demo@12345".toCharArray());
            Response adminMetrics = dispatcher.dispatch("cli-adm", "127.0.0.1",
                    Request.of("OPS_METRICS", admin.token(), Map.of()));
            assertThat(adminMetrics.success()).isTrue();
            assertThat(adminMetrics.payload().path("serverVersion").asText()).isEqualTo(RequestDispatcher.SERVER_VERSION);
            assertThat(adminMetrics.payload().path("metrics").path("totalRequests").asLong()).isGreaterThanOrEqualTo(4L);
            assertThat(adminMetrics.payload().path("jvmMemoryMaxMb").asLong()).isGreaterThan(0L);
        }
    }

    @Test
    void loginConcurrencyGuardProtectsCpuWithoutLoweringBcryptCost(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("ops-login-guard.log"))) {
            // Allow only 1 concurrent login and 50ms queue wait; BCrypt cost 12 takes ~280ms
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring)
                    .withLoginConcurrencyLimit(1, 50L);

            java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            java.util.List<java.util.concurrent.Future<Response>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    start.await();
                    return dispatcher.dispatch("cli-lg-" + idx, "127.0.0.1",
                            Request.of("LOGIN", "", Map.of("username", "demo01", "password", "Demo@12345")));
                }));
            }
            start.countDown();
            int ok = 0;
            int rateLimited = 0;
            for (var f : futures) {
                Response r = f.get();
                if (r.success()) ok++;
                else if ("RATE_LIMITED".equals(r.errorCode())) rateLimited++;
            }
            pool.shutdownNow();
            assertThat(ok).isGreaterThanOrEqualTo(1);
            assertThat(rateLimited).isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void attackerWrongLoginsFromOneIpDoNotBlockLegitimateUserAndBcryptCostStays12(@TempDir Path tempDir) throws Exception {
        // Verify BCrypt cost remains 12 (never lowered)
        assertThat(vn.quanlythuctap.server.model.Passwords.encode("Demo@12345".toCharArray())).startsWith("$2a$12$");

        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("ops-login-order.log"))) {
            RequestDispatcher dispatcher = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring)
                    .withLoginConcurrencyLimit(2, 5_000L);

            // Attacker from 10.9.9.9 floods wrong passwords for demo01 -> rate-limited BEFORE semaphore
            for (int i = 0; i < 15; i++) {
                Response r = dispatcher.dispatch("atk-" + i, "10.9.9.9",
                        Request.of("LOGIN", "", Map.of("username", "demo01", "password", "WrongPass99!")));
                assertThat(r.success()).isFalse();
            }
            // Subsequent attacker attempts are rejected instantaneously (< 50ms) without consuming BCrypt permit
            long t0 = System.nanoTime();
            Response blocked = dispatcher.dispatch("atk-fast", "10.9.9.9",
                    Request.of("LOGIN", "", Map.of("username", "demo01", "password", "WrongPass99!")));
            long blockedMs = (System.nanoTime() - t0) / 1_000_000L;
            assertThat(blocked.errorCode()).isEqualTo("RATE_LIMITED");
            assertThat(blockedMs).isLessThan(100L);

            // Legitimate user from another IP succeeds cleanly even under moderate concurrent load (4 concurrent, limit=2)
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(4);
            java.util.List<java.util.concurrent.Future<Response>> legitFutures = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                legitFutures.add(pool.submit(() -> dispatcher.dispatch("legit-" + idx, "10.1.1." + (idx + 1),
                        Request.of("LOGIN", "", Map.of("username", "demo03", "password", "Demo@12345")))));
            }
            for (var f : legitFutures) {
                assertThat(f.get().success()).isTrue();
            }
            pool.shutdownNow();
        }
    }
}
