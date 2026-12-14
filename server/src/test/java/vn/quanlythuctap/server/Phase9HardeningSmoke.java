package vn.quanlythuctap.server;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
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
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.AuditLogService;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.monitoring.MonitoringEvent;
import vn.quanlythuctap.server.monitoring.MonitoringEvent.EventType;
import vn.quanlythuctap.server.monitoring.MonitoringEvent.Severity;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLSocketFactory;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Phase 9 Independent Verification Suite:
 * - T12 controlled slow-handler timeout + isolation + reconnect
 * - Multi-client concurrency, response correlation, session isolation, load metrics
 * - TLS strict validation (valid, expired cert, wrong hostname, plaintext-to-TLS)
 * - MonitoringEngine bounds, queue overflow resilience, masking, bad log path resilience
 * - DbMonitor JDBC proxy commit/rollback/slow/error verification
 */
public final class Phase9HardeningSmoke {
    public static void main(String[] args) throws Exception {
        Path tempDir = Files.createTempDirectory("thuctap-phase9-");
        Path logFile = tempDir.resolve("monitoring.log");

        MonitoringEngine monitoring = new MonitoringEngine(logFile);
        DbMonitor.bindEngine(monitoring);

        testT12SlowHandlerTimeout(monitoring);
        testMultiClientLoadAndIsolation(monitoring);
        testTlsSecurityMatrix(tempDir, monitoring);
        testDbMonitorProxyAndBounds(monitoring);
        testMonitoringEngineStressAndResilience(tempDir, monitoring, logFile);

        monitoring.close();
        System.out.println("PASS PHASE 9 HARDENING SMOKE: T12 timeout, multi-client load, TLS matrix, DbMonitor proxy, and MonitoringEngine bounds verified.");
    }

    private static void testT12SlowHandlerTimeout(MonitoringEngine monitoring) throws Exception {
        DemoStore realStore = new DemoStore(new DemoAcademicCatalogStore());
        AtomicBoolean simulateSlow = new AtomicBoolean(false);
        WorkflowStore slowProxy = (WorkflowStore) Proxy.newProxyInstance(
                WorkflowStore.class.getClassLoader(),
                new Class<?>[]{WorkflowStore.class},
                (proxy, method, methodArgs) -> {
                    if ("rounds".equals(method.getName()) && simulateSlow.get()) {
                        Thread.sleep(1500);
                    }
                    return method.invoke(realStore, methodArgs);
                }
        );

        InternshipController controller = new InternshipController(slowProxy);
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(controller, null, null, sm, monitoring);

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 50, 10_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring)) {

            try (UnifiedSocketClient slowClient = new UnifiedSocketClient("127.0.0.1", server.port(),
                    2000, 1000, true, 2, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
                 UnifiedSocketClient fastClient = new UnifiedSocketClient("127.0.0.1", server.port())) {

                Session s1 = ProtocolEnvelope.mapper().treeToValue(
                        slowClient.send("LOGIN", "", Map.of("username", "sv01", "password", "Demo@12345")).payload(), Session.class);

                simulateSlow.set(true);
                boolean timedOut = false;
                try {
                    slowClient.send("ROUNDS", s1.token(), null);
                } catch (SocketTimeoutException expected) {
                    timedOut = true;
                }
                assertTrue(timedOut, "T12: slowClient must throw SocketTimeoutException");

                // Another client must still be served immediately while slow thread finishes
                Response fastPing = fastClient.send("PING", "", null);
                assertTrue(fastPing.success() && fastPing.payload().get("pong").asBoolean(),
                        "T12: fastClient blocked by slowClient");

                // Clear slow flag and verify slowClient reconnects cleanly with matching requestId
                simulateSlow.set(false);
                Thread.sleep(700);
                String customId = "t12-reconnect-" + UUID.randomUUID();
                Response recovered = slowClient.sendWithRequestId(customId, "PING", s1.token(), null);
                assertTrue(recovered.success() && customId.equals(recovered.requestId()),
                        "T12: reconnect or requestId correlation failed");
            }
        }
        System.out.println("  [OK] T12 Slow-handler timeout, thread isolation, and reconnect verified.");
    }

    private static void testMultiClientLoadAndIsolation(MonitoringEngine monitoring) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        InternshipController controller = new InternshipController(store);
        DocumentService docService = new DocumentService(store, store.documents());
        GradeService gradeService = new GradeService(store, new GradeRepository(ProtocolEnvelope.mapper(), null, null, null));
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(controller, docService, gradeService, sm, monitoring,
                new LoginRateLimiter(10, 60_000, 60_000));

        try (UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, 100, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring)) {

            int clientCount = 12;
            int requestsPerClient = 10;
            ExecutorService pool = Executors.newFixedThreadPool(clientCount);
            long startNs = System.nanoTime();
            long memBefore = usedMemoryBytes();

            List<Callable<Integer>> workers = new ArrayList<>();
            for (int c = 0; c < clientCount; c++) {
                final int idx = c;
                workers.add(() -> {
                    String user = (idx % 2 == 0) ? "sv01" : "demo_pdt";
                    int okCount = 0;
                    try (UnifiedSocketClient client = new UnifiedSocketClient("127.0.0.1", server.port())) {
                        Session session = ProtocolEnvelope.mapper().treeToValue(
                                client.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345")).payload(),
                                Session.class);
                        for (int r = 0; r < requestsPerClient; r++) {
                            String reqId = "load-" + idx + "-" + r + "-" + UUID.randomUUID();
                            if (idx % 2 == 0) {
                                Response resp = client.sendWithRequestId(reqId, "DOSSIERS", session.token(), null);
                                assertTrue(reqId.equals(resp.requestId()), "RequestId mismatch for sv01");
                                // Verify student cannot access PDT endpoint
                                boolean blocked = false;
                                try {
                                    client.send("PLAN_ROUNDS", session.token(), null);
                                } catch (BusinessException expected) {
                                    blocked = true;
                                }
                                assertTrue(blocked, "Session isolation breach: student accessed PLAN_ROUNDS");
                            } else {
                                Response resp = client.sendWithRequestId(reqId, "PLAN_ROUNDS", session.token(), null);
                                assertTrue(reqId.equals(resp.requestId()), "RequestId mismatch for demo_pdt");
                            }
                            okCount++;
                        }
                    }
                    return okCount;
                });
            }

            int totalOk = 0;
            for (Future<Integer> f : pool.invokeAll(workers)) {
                totalOk += f.get();
            }
            pool.shutdownNow();
            long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
            long memDeltaKb = (usedMemoryBytes() - memBefore) / 1024L;
            double rps = (totalOk * 1000.0) / elapsedMs;

            assertTrue(totalOk == clientCount * requestsPerClient, "Expected all load requests to succeed");

            // Invalid/expired token check
            try (UnifiedSocketClient badTokenClient = new UnifiedSocketClient("127.0.0.1", server.port())) {
                boolean unauth = false;
                try {
                    badTokenClient.send("DOSSIERS", "invalid-token-999", null);
                } catch (BusinessException expected) {
                    unauth = true;
                }
                assertTrue(unauth, "Invalid token must be rejected");
            }

            System.out.printf("  [OK] Multi-client load: %d clients, %d requests in %d ms (%.1f req/s), heap delta=%d KB.%n",
                    clientCount, totalOk, elapsedMs, rps, memDeltaKb);
        }
    }

    private static void testTlsSecurityMatrix(Path tempDir, MonitoringEngine monitoring) throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        ClientSessionManager sm = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(new InternshipController(store), null, null, sm, monitoring);
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();

        // 1. Valid cert for 127.0.0.1
        Path validKs = tempDir.resolve("valid-server.p12");
        Path validCert = tempDir.resolve("valid-server.cer");
        Path validTs = tempDir.resolve("valid-trust.p12");
        genCert(keytool, validKs, validCert, validTs, "CN=127.0.0.1", "SAN=IP:127.0.0.1", "-validity", "5");

        // 2. Expired end-entity cert signed by a valid CA in truststore
        Path caKs = tempDir.resolve("ca.p12");
        Path caCert = tempDir.resolve("ca.cer");
        Path expKs = tempDir.resolve("exp-server.p12");
        Path expCsr = tempDir.resolve("exp-server.csr");
        Path expCert = tempDir.resolve("exp-server.cer");
        Path expTs = tempDir.resolve("exp-trust.p12");
        genCert(keytool, caKs, caCert, expTs, "CN=Test CA", "BC=ca:true", "-validity", "30");
        runCmd(List.of(keytool, "-genkeypair", "-alias", "srv", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", expKs.toString(), "-storepass", "changeit",
                "-dname", "CN=127.0.0.1", "-validity", "5"));
        runCmd(List.of(keytool, "-certreq", "-alias", "srv", "-keystore", expKs.toString(),
                "-storepass", "changeit", "-file", expCsr.toString()));
        runCmd(List.of(keytool, "-gencert", "-alias", "srv", "-keystore", caKs.toString(),
                "-storepass", "changeit", "-infile", expCsr.toString(), "-outfile", expCert.toString(),
                "-ext", "SAN=IP:127.0.0.1", "-startdate", "-10d", "-validity", "2"));
        runCmd(List.of(keytool, "-importcert", "-alias", "ca", "-file", caCert.toString(),
                "-storetype", "PKCS12", "-keystore", expKs.toString(), "-storepass", "changeit", "-noprompt"));
        runCmd(List.of(keytool, "-importcert", "-alias", "srv", "-file", expCert.toString(),
                "-storetype", "PKCS12", "-keystore", expKs.toString(), "-storepass", "changeit", "-noprompt"));

        // 3. Wrong hostname cert (SAN=DNS:wrong.example.com)
        Path hostKs = tempDir.resolve("host-server.p12");
        Path hostCert = tempDir.resolve("host-server.cer");
        Path hostTs = tempDir.resolve("host-trust.p12");
        genCert(keytool, hostKs, hostCert, hostTs, "CN=wrong.example.com", "SAN=DNS:wrong.example.com", "-validity", "5");

        // Test Valid TLS + Plaintext rejection
        var validSsf = TlsContextFactory.createServerSocketFactory(validKs, "changeit".toCharArray(), "PKCS12");
        SSLSocketFactory validCsf = TlsContextFactory.createClientSocketFactory(validTs, "changeit".toCharArray(), "PKCS12", true);
        try (UnifiedSocketServer tlsServer = new UnifiedSocketServer("127.0.0.1", 0, 20, 4000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, validSsf, sm, dispatcher, monitoring)) {
            try (UnifiedSocketClient okClient = new UnifiedSocketClient("127.0.0.1", tlsServer.port(),
                    2000, 4000, false, 0, validCsf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                assertTrue(okClient.send("PING", "", null).success(), "Valid TLS handshake failed");
            }
            // Plaintext client connecting to TLS server must fail
            boolean plainRejected = false;
            try (UnifiedSocketClient plainClient = new UnifiedSocketClient("127.0.0.1", tlsServer.port(),
                    2000, 3000, false, 0, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                plainClient.send("PING", "", null);
            } catch (IOException expected) {
                plainRejected = true;
            }
            assertTrue(plainRejected, "Plaintext client to TLS server must be rejected");
        }

        // Test Expired Cert rejection
        var expSsf = TlsContextFactory.createServerSocketFactory(expKs, "changeit".toCharArray(), "PKCS12");
        SSLSocketFactory expCsf = TlsContextFactory.createClientSocketFactory(expTs, "changeit".toCharArray(), "PKCS12", true);
        try (UnifiedSocketServer expServer = new UnifiedSocketServer("127.0.0.1", 0, 20, 4000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, expSsf, sm, dispatcher, monitoring)) {
            boolean expRejected = false;
            try (UnifiedSocketClient client = new UnifiedSocketClient("127.0.0.1", expServer.port(),
                    2000, 3000, false, 0, expCsf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                client.send("PING", "", null);
            } catch (IOException expected) {
                expRejected = true;
            }
            assertTrue(expRejected, "Expired TLS certificate must be rejected");
        }

        // Test Hostname Mismatch rejection
        var hostSsf = TlsContextFactory.createServerSocketFactory(hostKs, "changeit".toCharArray(), "PKCS12");
        SSLSocketFactory hostCsf = TlsContextFactory.createClientSocketFactory(hostTs, "changeit".toCharArray(), "PKCS12", true);
        try (UnifiedSocketServer hostServer = new UnifiedSocketServer("127.0.0.1", 0, 20, 4000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, hostSsf, sm, dispatcher, monitoring)) {
            boolean hostRejected = false;
            try (UnifiedSocketClient client = new UnifiedSocketClient("127.0.0.1", hostServer.port(),
                    2000, 3000, false, 0, hostCsf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                client.send("PING", "", null);
            } catch (IOException expected) {
                hostRejected = true;
            }
            assertTrue(hostRejected, "Hostname mismatch TLS certificate must be rejected");
        }

        System.out.println("  [OK] TLS Security Matrix: valid, plaintext-rejected, expired-rejected, hostname-mismatch-rejected.");
    }

    private static void testDbMonitorProxyAndBounds(MonitoringEngine monitoring) throws Exception {
        PreparedStatement mockPs = (PreparedStatement) Proxy.newProxyInstance(
                PreparedStatement.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                (p, m, a) -> {
                    if ("executeUpdate".equals(m.getName())) {
                        Thread.sleep(260); // Trigger slow query >= 250ms
                        return 3;
                    }
                    if ("executeQuery".equals(m.getName())) {
                        throw new SQLException("Simulated table missing", "42S02", 1146);
                    }
                    return null;
                }
        );
        Connection mockConn = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (p, m, a) -> switch (m.getName()) {
                    case "prepareStatement" -> mockPs;
                    case "getAutoCommit" -> false;
                    default -> null;
                }
        );

        DbMonitor.setRequestId("req-db-proxy-1");
        try (Connection monitored = DbMonitor.wrapConnection(mockConn, "Phase9DbTest")) {
            PreparedStatement ps = monitored.prepareStatement("UPDATE ho_so SET trang_thai=? WHERE id=?");
            int rows = ps.executeUpdate();
            assertTrue(rows == 3, "Expected affected rows == 3");
            monitored.commit();

            boolean sqlErrCaught = false;
            try {
                monitored.prepareStatement("SELECT * FROM missing_table").executeQuery();
            } catch (SQLException expected) {
                sqlErrCaught = true;
            }
            assertTrue(sqlErrCaught, "Expected SQLException from proxy");
            monitored.rollback();
        } finally {
            DbMonitor.clearRequestId();
        }

        Thread.sleep(150);
        var snap = monitoring.snapshot();
        assertTrue(snap.slowDbQueries() >= 1, "Expected >= 1 slow query recorded");
        assertTrue(snap.failedDbQueries() >= 1, "Expected >= 1 failed query recorded");
        assertTrue(monitoring.recentDbQueries().stream().anyMatch(q -> "TX_COMMIT".equals(q.queryType()))
                && monitoring.recentDbQueries().stream().anyMatch(q -> "TX_ROLLBACK".equals(q.queryType())),
                "Expected TX_COMMIT and TX_ROLLBACK recorded");
        System.out.println("  [OK] DbMonitor proxy: slow query, affected rows, commit, rollback, SQL error verified.");
    }

    private static void testMonitoringEngineStressAndResilience(
            Path tempDir,
            MonitoringEngine monitoring,
            Path logFile
    ) throws Exception {
        // Flood 3500 events (> QUEUE_CAPACITY 2048 and > MAX_MEMORY_EVENTS 1000)
        for (int i = 0; i < 3500; i++) {
            monitoring.publish(MonitoringEvent.create(
                    EventType.REQUEST_COMPLETED, Severity.INFO,
                    "req-" + i, "cli-stress", "sv01", "Stress", 1, "OK",
                    Map.of("password", "SuperSecretPass!" + i, "token", "Tok-Secret-" + i)
            ));
        }
        Thread.sleep(600);
        assertTrue(monitoring.recentEvents().size() <= 1000,
                "Ring buffer exceeded 1000: " + monitoring.recentEvents().size());

        String logText = Files.readString(logFile, StandardCharsets.UTF_8);
        assertTrue(!logText.contains("SuperSecretPass!"), "Sensitive password leaked in monitoring log!");
        assertTrue(!logText.contains("Tok-Secret-"), "Sensitive token leaked in monitoring log!");
        assertTrue(logText.contains("\"password\":\"***\"") && logText.contains("\"token\":\"***\""),
                "Expected structured JSON masking (\"***\") for password/token in monitoring log");

        // Dedicated masking verification (no queue overflow) covering direct sensitive keys,
        // MonitoringEngine-only keys (mat_khau/otp), Bearer tokens inside nested JSON values,
        // nested secrets under sensitive keys, and AuditLogService nested JSON redaction.
        Path maskLog = tempDir.resolve("monitoring-mask-check.log");
        String rawPass = "LiveSecretPass!2026";
        String rawMatKhau = "MatKhauBiMat!2026";
        String rawTok = "LiveSecretTok-998877";
        String rawOtp = "OTP-847291";
        String rawAuthBearer = "eyJhbGciOi.LiveAuthSig-777";
        String rawNestedKeyPass = "NestedKeyPass!555";
        String rawNestedBearer = "NestedBearerTok-444";
        try (MonitoringEngine maskEngine = new MonitoringEngine(maskLog)) {
            maskEngine.publish(new MonitoringEvent(
                    "evt-mask-1", java.time.Instant.now(), "req-mask-1", "cli-mask", "sv01",
                    EventType.SECURITY_EVENT, Severity.WARNING, "Auth", 5, "MASK_CHECK",
                    Map.of(
                            "password", rawPass,
                            "mat_khau", rawMatKhau,
                            "token", rawTok,
                            "otp", rawOtp,
                            "authorization", "Bearer " + rawAuthBearer,
                            "nested_secret", "{\"inner\":{\"password\":\"" + rawNestedKeyPass + "\"}}",
                            "detail", "{\"request\":{\"header\":\"Bearer " + rawNestedBearer + "\",\"note\":\"ok\"}}"
                    )
            ));
            long deadline = System.currentTimeMillis() + 3000;
            while ((!Files.exists(maskLog) || Files.size(maskLog) == 0) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
        }
        String maskText = Files.readString(maskLog, StandardCharsets.UTF_8);
        assertTrue(!maskText.isBlank(), "Expected mask check log line to be written");
        for (String secret : List.of(rawPass, rawMatKhau, rawTok, rawOtp, rawAuthBearer, rawNestedKeyPass, rawNestedBearer)) {
            assertTrue(!maskText.contains(secret), "Secret leaked into structured monitoring log: " + secret);
        }
        var row = ProtocolEnvelope.mapper().readTree(maskText.lines().findFirst().orElseThrow());
        var meta = row.path("meta");
        assertTrue("***".equals(meta.path("password").asText()), "Expected meta.password == ***");
        assertTrue("***".equals(meta.path("mat_khau").asText()), "Expected meta.mat_khau == ***");
        assertTrue("***".equals(meta.path("token").asText()), "Expected meta.token == ***");
        assertTrue("***".equals(meta.path("otp").asText()), "Expected meta.otp == ***");
        assertTrue("***".equals(meta.path("authorization").asText()), "Expected meta.authorization == ***");
        assertTrue("***".equals(meta.path("nested_secret").asText()), "Expected meta.nested_secret == ***");
        assertTrue(meta.path("detail").asText().contains("Bearer ***"), "Expected nested Bearer redacted to Bearer ***");

        // Verify AuditLogService nested JSON redaction across non-sensitive metadata fields
        String nestedAuditPass = "NestedAuditPass!999";
        String nestedAuditTok = "NestedAuditTok-999";
        String nestedAuditBearer = "NestedAuditBearer-999";
        try (MonitoringEngine auditMem = new MonitoringEngine(null)) {
            auditMem.publish(MonitoringEvent.create(
                    EventType.SECURITY_EVENT, Severity.INFO,
                    "req-audit-nest", "cli-audit", "demo_admin", "AuditMask", 2, "OK",
                    Map.of("payload", "{\"outer\":{\"nested\":{\"password\":\"" + nestedAuditPass
                            + "\",\"refresh_token\":\"" + nestedAuditTok
                            + "\",\"header\":\"Bearer " + nestedAuditBearer + "\"}}}")
            ));
            long deadline = System.currentTimeMillis() + 3000;
            while (auditMem.recentEvents().isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(30);
            }
            AuditLogService auditService = new AuditLogService(auditMem, null, null, null);
            Session admin = new Session("tok-admin", 1, "Quản trị", "QUAN_TRI", false, true);
            var page = auditService.query(admin, "demo_admin", "AuditMask", null, null, 0, 10);
            assertTrue(!page.items().isEmpty(), "Expected nested-secret audit entry to be returned");
            String detail = page.items().get(0).detail();
            assertTrue(!detail.contains(nestedAuditPass) && !detail.contains(nestedAuditTok) && !detail.contains(nestedAuditBearer),
                    "Nested secret leaked in AuditLogService output: " + detail);
            assertTrue(detail.contains("\"password\":\"***\"")
                    && detail.contains("\"refresh_token\":\"***\"")
                    && detail.contains("Bearer ***"),
                    "Expected AuditLogService to mask nested JSON secrets with ***: " + detail);
        }

        // Test bad log path resilience (directory as log file)
        Path dirAsFile = tempDir.resolve("dir-not-file");
        Files.createDirectories(dirAsFile);
        try (MonitoringEngine badPathEngine = new MonitoringEngine(dirAsFile)) {
            badPathEngine.publish(MonitoringEvent.create(
                    EventType.SERVER_ERROR, Severity.ERROR, "req-bad", "-", "-", "Test", 0, "ERR", Map.of()));
            Thread.sleep(150);
            assertTrue(badPathEngine.recentEvents().size() == 1, "Bad log path must not break in-memory monitoring");
        }
        System.out.println("  [OK] MonitoringEngine stress: ring buffer bounded (<=1000), structured masking & nested audit redaction verified, bad-path resilient.");
    }

    private static void genCert(String keytool, Path ks, Path cert, Path ts, String dname, String san, String... extra)
            throws Exception {
        List<String> genCmd = new ArrayList<>(List.of(
                keytool, "-genkeypair", "-alias", "srv", "-keyalg", "RSA", "-keysize", "2048",
                "-storetype", "PKCS12", "-keystore", ks.toString(), "-storepass", "changeit",
                "-dname", dname, "-ext", san
        ));
        genCmd.addAll(List.of(extra));
        runCmd(genCmd);
        runCmd(List.of(keytool, "-exportcert", "-alias", "srv", "-keystore", ks.toString(),
                "-storepass", "changeit", "-file", cert.toString(), "-noprompt"));
        runCmd(List.of(keytool, "-importcert", "-alias", "srv", "-file", cert.toString(),
                "-storetype", "PKCS12", "-keystore", ts.toString(), "-storepass", "changeit", "-noprompt"));
    }

    private static void runCmd(List<String> cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        if (code != 0) throw new IllegalStateException("Command failed (" + code + "): " + out);
    }

    private static long usedMemoryBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
