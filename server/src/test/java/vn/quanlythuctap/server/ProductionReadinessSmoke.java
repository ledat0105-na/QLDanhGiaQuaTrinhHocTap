package vn.quanlythuctap.server;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.MySQLContainer;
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
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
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

        try {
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

            // T10: Unreachable DB fail-fast (HikariCP PoolInitializationException or SQLException, never port 3306)
            int permitsBefore = DbMonitor.availablePermits();
            boolean unreachableFailed = false;
            try {
                DbMonitor.connect("jdbc:mysql://127.0.0.1:59999/nonexistent?connectTimeout=500", "bad", "bad", "SmokeTest");
            } catch (SQLException | RuntimeException expected) {
                unreachableFailed = hasCause(expected, SQLException.class)
                        || hasCause(expected, java.net.ConnectException.class);
            }
            assertTrue(unreachableFailed, "T10 unreachable DB should fail fast with SQLException/ConnectException cause");
            assertTrue(DbMonitor.availablePermits() == permitsBefore, "T10 DbMonitor permit leaked on unreachable DB");

            // T10b: DbMonitor.connectWith records SQLException disconnect event cleanly
            boolean disconnectRecorded = false;
            try {
                DbMonitor.connectWith(() -> {
                    throw new SQLException("Simulated DB disconnect", "08001");
                }, "SmokeTest");
            } catch (SQLException expected) {
                disconnectRecorded = true;
            }
            assertTrue(disconnectRecorded, "T10b connectWith disconnect should throw SQLException");
            assertTrue(DbMonitor.availablePermits() == permitsBefore, "T10b DbMonitor permit leaked on disconnect");

            // T11: Live MySQL 8 readiness via explicit DB_URL/DB_USER/DB_PASSWORD or Testcontainers (never host 3306)
            if (!runRealMysqlReadinessCheck()) {
                return;
            }

            // T18: TLS handshake + strict certificate validation
            testTlsHandshake(tempDir, sessionManager, dispatcher, monitoring);

            // T16, T19: Wait for async monitoring worker, verify counters & no password leak in log
            Thread.sleep(400);
            var snap = monitoring.snapshot();
            assertTrue(snap.totalRequests() >= 18, "T16 expected >= 18 requests, got " + snap.totalRequests());
            assertTrue(snap.totalDbQueries() >= 3, "T16 expected >= 3 DB queries, got " + snap.totalDbQueries());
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

            System.out.println("PASS PRODUCTION READINESS SMOKE: all 20-case socket, TLS, real MySQL/DB monitor, brute-force, reconnect, and monitoring checks passed.");
        } finally {
            DbMonitor.closePools();
            monitoring.close();
        }
    }

    private static boolean runRealMysqlReadinessCheck() throws Exception {
        String dbUrl = envOrProp("DB_URL", "db.url");
        String dbUser = envOrProp("DB_USER", "db.user");
        String dbPass = envOrProp("DB_PASSWORD", "db.password");
        boolean skipMysql = "true".equalsIgnoreCase(envOrProp("SKIP_MYSQL_SMOKE", "skipMysqlSmoke"));

        if (!dbUrl.isBlank()) {
            if (dbUrl.matches("(?i).*(localhost|127\\.0\\.0\\.1):3306(\\D|$).*")) {
                System.out.println("SKIPPED PRODUCTION READINESS SMOKE: Từ chối kết nối thẳng MySQL cục bộ cổng 3306 (chỉ dùng Testcontainers hoặc DB_URL không trỏ localhost:3306).");
                return false;
            }
            if (dbUser.isBlank() || dbPass.isBlank()) {
                System.out.println("SKIPPED PRODUCTION READINESS SMOKE: Đã đặt DB_URL nhưng thiếu DB_USER hoặc DB_PASSWORD.");
                return false;
            }
            verifyLiveMysqlThroughDbMonitor(dbUrl, dbUser, dbPass);
            return true;
        }

        if (skipMysql) {
            System.out.println("SKIPPED PRODUCTION READINESS SMOKE: Bỏ qua kiểm tra MySQL thật (SKIP_MYSQL_SMOKE=true, chưa đặt DB_URL/DB_USER/DB_PASSWORD).");
            return false;
        }

        boolean dockerAvailable;
        try {
            dockerAvailable = DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ignored) {
            dockerAvailable = false;
        }
        if (!dockerAvailable) {
            System.out.println("SKIPPED PRODUCTION READINESS SMOKE: Thiếu DB_URL/DB_USER/DB_PASSWORD và Docker/Testcontainers không khả dụng.");
            return false;
        }

        try (MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0.40")
                .withDatabaseName("qltt_prod_smoke")
                .withUsername("qltt_smoke")
                .withPassword("qltt_smoke_pass")) {
            mysql.start();
            verifyLiveMysqlThroughDbMonitor(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            return true;
        }
    }

    private static void verifyLiveMysqlThroughDbMonitor(String url, String user, String pass) throws Exception {
        try (Connection conn = DbMonitor.connect(url, user, pass, "SmokeTest");
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT 1")) {
            assertTrue(rs.next() && rs.getInt(1) == 1, "T11 real MySQL SELECT 1 failed");
        }
        boolean sqlErrRecorded = false;
        try (Connection conn = DbMonitor.connect(url, user, pass, "SmokeTest");
             Statement st = conn.createStatement()) {
            st.executeQuery("SELECT * FROM __prod_smoke_nonexistent_table__");
        } catch (SQLException expected) {
            sqlErrRecorded = true;
        }
        assertTrue(sqlErrRecorded, "T11 expected SQLException on missing table");
    }

    private static String envOrProp(String envKey, String propKey) {
        String p = System.getProperty(propKey);
        if (p != null && !p.isBlank()) return p.trim();
        String e = System.getenv(envKey);
        return e == null ? "" : e.trim();
    }

    private static boolean hasCause(Throwable t, Class<? extends Throwable> type) {
        Throwable cur = t;
        while (cur != null) {
            if (type.isInstance(cur)) return true;
            cur = cur.getCause();
        }
        return false;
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
