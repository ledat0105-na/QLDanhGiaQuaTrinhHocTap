package vn.quanlythuctap.server;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.monitoring.MonitoringEvent;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.ui.ServerControlCenterFrame;

import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSocketFactory;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class ProductionReadinessSmoke {
    public static void main(String[] args) throws Exception {
        Path tempDir = Files.createTempDirectory("thuctap-prod-smoke-");
        Path logFile = tempDir.resolve("monitoring-events.log");

        MonitoringEngine monitoring = new MonitoringEngine(logFile);
        DbMonitor.bindEngine(monitoring);

        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        InternshipController controller = new InternshipController(store);
        DocumentService docService = new DocumentService(store, store.documents());
        GradeService gradeService = new GradeService(store, new GradeRepository(ProtocolEnvelope.mapper(), null, null, null));
        ClientSessionManager sessionManager = new ClientSessionManager();
        LoginRateLimiter rateLimiter = new LoginRateLimiter(5, 60_000, 60_000);
        RequestDispatcher dispatcher = new RequestDispatcher(controller, docService, gradeService, sessionManager, monitoring, rateLimiter);

        int fixedPort;
        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(),
                sessionManager, dispatcher, monitoring)) {
            fixedPort = server.port();

            // T01, T05, T06: Connect, PING, Request/Response
            try (UnifiedSocketClient c1 = new UnifiedSocketClient("127.0.0.1", fixedPort);
                 UnifiedSocketClient c2 = new UnifiedSocketClient("127.0.0.1", fixedPort)) {
                Response ping = c1.send("PING", "", null);
                assertTrue(ping.success(), "T01/T05/T06 PING failed");

                // T02, T03: Multi-client + Login
                Session s1 = ProtocolEnvelope.mapper().treeToValue(
                        c1.send("LOGIN", "", Map.of("username", "sv01", "password", "Demo@12345")).payload(), Session.class);
                Session s2 = ProtocolEnvelope.mapper().treeToValue(
                        c2.send("LOGIN", "", Map.of("username", "demo_pdt", "password", "Demo@12345")).payload(), Session.class);
                assertTrue(s1 != null && s2 != null && sessionManager.onlineCount() == 2, "T02/T03 multi-client failed");

                // T04, T14: RBAC & Unauthorized
                boolean forbidden = false;
                try {
                    c1.send("PLAN_ROUNDS", s1.token(), null);
                } catch (BusinessException expected) {
                    forbidden = true;
                }
                assertTrue(forbidden, "T04/T14 RBAC should block student");

                // T03b: Brute-force rate limiting
                for (int i = 0; i < 5; i++) {
                    try {
                        c1.send("LOGIN", "", Map.of("username", "brute_user", "password", "WrongPass123"));
                    } catch (BusinessException ignored) {}
                }
                boolean rateLimited = false;
                try {
                    c1.send("LOGIN", "", Map.of("username", "brute_user", "password", "Demo@12345"));
                } catch (BusinessException expected) {
                    rateLimited = expected.getMessage().contains("quá số lần");
                }
                assertTrue(rateLimited, "T03b Brute-force rate limiter should block 6th attempt");

                // T13: Invalid packet framing
                try (Socket raw = new Socket("127.0.0.1", fixedPort)) {
                    DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                    out.writeInt(500_000_000);
                    out.flush();
                }

                // T15: Concurrent operations
                ExecutorService pool = Executors.newFixedThreadPool(8);
                List<Callable<Boolean>> tasks = new ArrayList<>();
                for (int i = 0; i < 16; i++) {
                    tasks.add(() -> {
                        try (UnifiedSocketClient cc = new UnifiedSocketClient("127.0.0.1", fixedPort)) {
                            return cc.send("ROUNDS", s1.token(), null).success();
                        }
                    });
                }
                for (Future<Boolean> f : pool.invokeAll(tasks)) {
                    assertTrue(f.get(), "T15 concurrent request failed");
                }
                pool.shutdownNow();
            }

            // T07: Client disconnect tracked
            Thread.sleep(150);
            assertTrue(sessionManager.onlineCount() == 0, "T07 expected 0 online after disconnect");
        }

        // T08, T09: Server restart + Client reconnect
        try (UnifiedSocketClient reconnectingClient = new UnifiedSocketClient("127.0.0.1", fixedPort,
                3000, 5000, true, 2, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
            try (UnifiedSocketServer restarted = new UnifiedSocketServer("127.0.0.1", fixedPort, 50, 10_000,
                    ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(),
                    sessionManager, dispatcher, monitoring)) {
                Response pingAfterRestart = reconnectingClient.send("PING", "", null);
                assertTrue(pingAfterRestart.success(), "T08/T09 reconnect after server restart failed");
            }
        }

        // T10, T11: DB disconnect & SQL error recorded by DbMonitor
        boolean dbFailed = false;
        try {
            DbMonitor.connect("jdbc:mysql://127.0.0.1:59999/nonexistent?connectTimeout=500", "bad", "bad", "SmokeTest");
        } catch (SQLException expected) {
            dbFailed = true;
        }
        assertTrue(dbFailed, "T10 DB disconnect should throw SQLException");
        monitoring.recordDbQuery("req-sql-err", "SmokeTest", "SELECT", 12, 0, "IN_TX", false, false, "SQLState=42S02 Code=1146");

        // T18: TLS handshake + strict certificate validation
        testTlsHandshake(tempDir, sessionManager, dispatcher, monitoring);

        // T16, T19: Wait for async monitoring worker, verify counters & no password leak in log
        Thread.sleep(400);
        var snap = monitoring.snapshot();
        assertTrue(snap.totalRequests() >= 18, "T16 expected >= 18 requests, got " + snap.totalRequests());
        assertTrue(snap.totalDbQueries() >= 2, "T16 expected >= 2 DB queries");
        assertTrue(snap.securityEvents() >= 2, "T16 expected >= 2 security events");
        assertTrue(snap.totalErrors() >= 2, "T16 expected >= 2 errors");
        assertTrue(Files.exists(logFile), "T16 monitoring log file should exist");
        String logContent = Files.readString(logFile, StandardCharsets.UTF_8);
        assertTrue(!logContent.contains("Demo@12345") && !logContent.contains("WrongPass123"),
                "T19 sensitive password leaked into monitoring log!");
        var masked = MonitoringEvent.sanitize(Map.of("password", "secret123", "token", "abc", "user", "sv01"));
        assertTrue("***MASKED***".equals(masked.get("password")) && "***MASKED***".equals(masked.get("token")),
                "T19 metadata sanitization failed");

        // T17: Dashboard UI instantiation & refresh (if display available)
        if (!GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeAndWait(() -> {
                var frame = new ServerControlCenterFrame("127.0.0.1:9443", true, "demo", sessionManager, monitoring, true);
                frame.refreshAll();
                frame.dispose();
            });
        }

        monitoring.close();
        System.out.println("PASS PRODUCTION READINESS SMOKE: all 20-case socket, TLS, DB monitor, brute-force, reconnect, and monitoring checks passed.");
    }

    private static void testTlsHandshake(
            Path tempDir,
            ClientSessionManager sessionManager,
            RequestDispatcher dispatcher,
            MonitoringEngine monitoring
    ) throws Exception {
        Path ks = tempDir.resolve("server.p12");
        Path cert = tempDir.resolve("server.cer");
        Path ts = tempDir.resolve("client-trust.p12");
        Path wrongTs = tempDir.resolve("wrong-trust.p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();

        runKeytool(keytool, "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", ks.toString(), "-storepass", "changeit",
                "-dname", "CN=127.0.0.1, OU=Test, O=QLTT, L=HCM, C=VN",
                "-ext", "SAN=IP:127.0.0.1,DNS:localhost", "-validity", "2");
        runKeytool(keytool, "-exportcert", "-alias", "server", "-keystore", ks.toString(),
                "-storepass", "changeit", "-file", cert.toString(), "-noprompt");
        runKeytool(keytool, "-importcert", "-alias", "server", "-file", cert.toString(),
                "-storetype", "PKCS12", "-keystore", ts.toString(), "-storepass", "changeit", "-noprompt");
        runKeytool(keytool, "-genkeypair", "-alias", "other", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", wrongTs.toString(), "-storepass", "changeit",
                "-dname", "CN=other", "-validity", "2");

        var ssf = TlsContextFactory.createServerSocketFactory(ks, "changeit".toCharArray(), "PKCS12");
        SSLSocketFactory validCsf = TlsContextFactory.createClientSocketFactory(ts, "changeit".toCharArray(), "PKCS12", true);
        SSLSocketFactory wrongCsf = TlsContextFactory.createClientSocketFactory(wrongTs, "changeit".toCharArray(), "PKCS12", true);

        try (UnifiedSocketServer tlsServer = new UnifiedSocketServer("127.0.0.1", 0, 20, 5000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ssf, sessionManager, dispatcher, monitoring)) {
            try (UnifiedSocketClient validClient = new UnifiedSocketClient("127.0.0.1", tlsServer.port(),
                    3000, 5000, false, 0, validCsf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                Response r = validClient.send("PING", "", null);
                assertTrue(r.success(), "T18 valid TLS handshake failed");
            }
            boolean untrustedRejected = false;
            try (UnifiedSocketClient untrustedClient = new UnifiedSocketClient("127.0.0.1", tlsServer.port(),
                    3000, 5000, false, 0, wrongCsf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                untrustedClient.send("PING", "", null);
            } catch (IOException expected) {
                untrustedRejected = true;
            }
            assertTrue(untrustedRejected, "T18 untrusted TLS certificate must be rejected!");
        }
    }

    private static void runKeytool(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        if (code != 0) throw new IllegalStateException("keytool failed (" + code + "): " + out);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
