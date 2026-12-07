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
}
