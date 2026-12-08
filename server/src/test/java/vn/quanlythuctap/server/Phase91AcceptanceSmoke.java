package vn.quanlythuctap.server;

import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.UnifiedServerMain.AppEnv;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLServerSocketFactory;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Phase 9.1 Server Acceptance Smoke Test:
 * - Task 1: PRODUCTION TLS fail-closed enforcement
 * - Task 2: DbMonitor semaphore pool exhaustion & release on close / SQLException
 * - Task 4: Connection limit enforcement & graceful shutdown
 */
public final class Phase91AcceptanceSmoke {
    public static void main(String[] args) throws Exception {
        Path tempDir = Files.createTempDirectory("thuctap-p91-");
        MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("p91.log"));
        DbMonitor.bindEngine(monitoring);

        testProductionTlsFailClosed(tempDir);
        testDbMonitorSemaphoreAndRelease(monitoring);
        testConnectionLimitAndGracefulShutdown(monitoring);

        monitoring.close();
        System.out.println("PASS PHASE 9.1 ACCEPTANCE SMOKE: PRODUCTION TLS fail-closed, DbMonitor semaphore/release, connection limit, and graceful shutdown verified.");
    }

    private static void testProductionTlsFailClosed(Path tempDir) throws Exception {
        // 1. PRODUCTION with TLS disabled must fail
        boolean rejectedPlain = false;
        try {
            UnifiedServerMain.resolveServerSocketFactory(AppEnv.PRODUCTION, false, "", new char[0], "PKCS12");
        } catch (IllegalStateException expected) {
            rejectedPlain = true;
        }
        assertTrue(rejectedPlain, "PRODUCTION must refuse plaintext TCP startup");

        // 2. PRODUCTION with missing keystore path must fail
        boolean rejectedMissingPath = false;
        try {
            UnifiedServerMain.resolveServerSocketFactory(AppEnv.PRODUCTION, true, "", "pass".toCharArray(), "PKCS12");
        } catch (IllegalArgumentException expected) {
            rejectedMissingPath = true;
        }
        assertTrue(rejectedMissingPath, "PRODUCTION must refuse blank keystore path");

        // 3. PRODUCTION with non-existent keystore file must fail
        boolean rejectedMissingFile = false;
        try {
            UnifiedServerMain.resolveServerSocketFactory(AppEnv.PRODUCTION, true,
                    tempDir.resolve("missing.p12").toString(), "pass".toCharArray(), "PKCS12");
        } catch (IOException expected) {
            rejectedMissingFile = true;
        }
        assertTrue(rejectedMissingFile, "PRODUCTION must refuse missing keystore file");

        // 4. Generate valid keystore and verify wrong password fails while right password succeeds
        Path ks = tempDir.resolve("prod.p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process p = new ProcessBuilder(List.of(
                keytool, "-genkeypair", "-alias", "srv", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", ks.toString(), "-storepass", "changeit",
                "-dname", "CN=127.0.0.1", "-validity", "2"
        )).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (p.waitFor() != 0) throw new IllegalStateException("keytool failed: " + out);

        boolean rejectedBadPass = false;
        try {
            UnifiedServerMain.resolveServerSocketFactory(AppEnv.PRODUCTION, true, ks.toString(), "wrongpass".toCharArray(), "PKCS12");
        } catch (IOException expected) {
            rejectedBadPass = true;
        }
        assertTrue(rejectedBadPass, "PRODUCTION must refuse wrong keystore password");

        ServerSocketFactory ssf = UnifiedServerMain.resolveServerSocketFactory(
                AppEnv.PRODUCTION, true, ks.toString(), "changeit".toCharArray(), "PKCS12");
        assertTrue(ssf instanceof SSLServerSocketFactory, "PRODUCTION with valid keystore must return SSLServerSocketFactory");

        // 5. DEVELOPMENT & TEST still allow plaintext TCP for local smoke tests
        assertTrue(UnifiedServerMain.resolveServerSocketFactory(AppEnv.DEVELOPMENT, false, "", new char[0], "PKCS12") != null,
                "DEVELOPMENT must allow plaintext");
        assertTrue(UnifiedServerMain.resolveServerSocketFactory(AppEnv.TEST, false, "", new char[0], "PKCS12") != null,
                "TEST must allow plaintext");

        System.out.println("  [OK] Task 1: PRODUCTION TLS fail-closed verified.");
    }

    private static void testDbMonitorSemaphoreAndRelease(MonitoringEngine monitoring) throws Exception {
        DbMonitor.configurePool(1, 120);
        try {
            Connection rawConn = (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, args) -> null
            );

            // Hold the single permit
            Connection held = DbMonitor.connectWith(() -> rawConn, "P91PoolTest");
            assertTrue(DbMonitor.availablePermits() == 0, "Expected 0 permits while connection held");

            // Second concurrent attempt must fail with pool exhaustion
            boolean exhausted = false;
            try {
                DbMonitor.connectWith(() -> rawConn, "P91PoolTest");
            } catch (SQLException expected) {
                exhausted = expected.getMessage().contains("Connection pool");
            }
            assertTrue(exhausted, "Expected pool exhaustion SQLException");

            // Closing held connection must release permit (even if close() is called twice)
            held.close();
            held.close();
            assertTrue(DbMonitor.availablePermits() == 1, "Expected 1 permit after close");

            // Failed opener throwing SQLException must also release permit
            boolean openerFailed = false;
            try {
                DbMonitor.connectWith(() -> {
                    throw new SQLException("Simulated connect failure", "08001");
                }, "P91PoolTest");
            } catch (SQLException expected) {
                openerFailed = true;
            }
            assertTrue(openerFailed && DbMonitor.availablePermits() == 1, "Expected permit released on SQLException");
        } finally {
            DbMonitor.configurePool(32, 3000);
        }
        System.out.println("  [OK] Task 2: DbMonitor semaphore exhaustion and release verified.");
    }

    private static void testConnectionLimitAndGracefulShutdown(MonitoringEngine monitoring) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(new InternshipController(store), null, null, sm, monitoring);

        int boundPort;
        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 2, 5000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             UnifiedSocketClient c1 = new UnifiedSocketClient("127.0.0.1", server.port());
             UnifiedSocketClient c2 = new UnifiedSocketClient("127.0.0.1", server.port())) {
            boundPort = server.port();
            assertTrue(c1.send("PING", "", null).success(), "c1 PING failed");
            assertTrue(c2.send("PING", "", null).success(), "c2 PING failed");

            // 3rd client exceeds maxConnections=2 and must be rejected
            boolean rejected3rd = false;
            try (UnifiedSocketClient c3 = new UnifiedSocketClient("127.0.0.1", boundPort,
                    2000, 2000, false, 0, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                c3.send("PING", "", null);
            } catch (IOException expected) {
                rejected3rd = true;
            }
            assertTrue(rejected3rd, "3rd client should be rejected when maxConnections=2");
        }

        // Graceful shutdown: port must be released immediately after server.close()
        try (ServerSocket rebindCheck = new ServerSocket(boundPort)) {
            assertTrue(rebindCheck.getLocalPort() == boundPort, "Port was not released on graceful shutdown");
        }
        System.out.println("  [OK] Task 4: Connection limit and graceful shutdown verified.");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
