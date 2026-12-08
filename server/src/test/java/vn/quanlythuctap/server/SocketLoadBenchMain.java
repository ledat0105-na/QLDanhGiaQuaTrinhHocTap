package vn.quanlythuctap.server;

import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.model.Passwords;

import javax.net.SocketFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Separated load & component benchmark against live Docker Compose (MySQL 8 + Unified TLS Socket 9443).
 * Measures:
 *   1. Component timings: BCrypt (cost 12), DriverManager.getConnection, SQL query on open conn,
 *      and UnifiedSocketServer worker queue wait at >32 persistent clients.
 *   2. Scenario A: 100 concurrent LOGIN burst (repeated 3 runs).
 *   3. Scenario B: Pre-authenticated READ (DOSSIERS, >=30 req/conn, 20% warmup discarded, 3 runs)
 *      at concurrency=30 (within corePoolSize) and concurrency=100 (persistent session reuse).
 *   4. Scenario C: Pre-authenticated WRITE (NOTIFICATIONS_READ, >=30 req/conn, 20% warmup discarded, 3 runs)
 *      at concurrency=30 and concurrency=100.
 */
public final class SocketLoadBenchMain {
    private static final String[] USERS = {"demo01", "demo03", "demo_gv", "demo_pdt", "demo_admin"};
    private static final int REQS_PER_CONN = 35; // >= 30; first 20% (7) discarded as warmup -> 28 measured
    private static final int WARMUP_REQS = 7;    // 20% of 35
    private static final int RUNS = 3;

    public static void main(String[] args) throws Exception {
        if (args.length >= 4 && "--jdbc-only".equals(args[0])) {
            measureJdbcConnectAndQuery(args[1], args[2], args[3]);
            return;
        }
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 9443;
        String truststore = args.length > 2 ? args[2] : "";
        String trustpass = args.length > 3 ? args[3] : "";
        String jdbcUrl = args.length > 4 ? args[4] : "";
        String jdbcUser = args.length > 5 ? args[5] : "";
        String jdbcPass = args.length > 6 ? args[6] : "";

        SocketFactory sf = truststore.isBlank()
                ? SocketFactory.getDefault()
                : TlsContextFactory.createClientSocketFactory(Path.of(truststore), trustpass.toCharArray(), "PKCS12", false);

        System.out.println("=== 1. COMPONENT PROFILING ===");
        measureBcrypt();
        if (!jdbcUrl.isBlank()) {
            measureJdbcConnectAndQuery(jdbcUrl, jdbcUser, jdbcPass);
        }
        measureSocketQueueWait(host, port, sf);

        System.out.println("\n=== 2. SCENARIO A: 100 CONCURRENT LOGIN BURST (3 RUNS) ===");
        for (int run = 1; run <= RUNS; run++) {
            runLoginBurst(host, port, sf, 100, run);
        }

        for (int concurrency : new int[]{10, 50, 100}) {
            System.out.printf("%n=== 3. SCENARIO B: PRE-AUTH READ (DOSSIERS) concurrency=%d (%d req/conn, drop %d warmup, 3 RUNS) ===%n",
                    concurrency, REQS_PER_CONN, WARMUP_REQS);
            for (int run = 1; run <= RUNS; run++) {
                runPreAuthOps(host, port, sf, concurrency, "DOSSIERS", Map.of(), run);
            }

            System.out.printf("%n=== 4. SCENARIO C: PRE-AUTH WRITE (NOTIFICATIONS_READ) concurrency=%d (%d req/conn, drop %d warmup, 3 RUNS) ===%n",
                    concurrency, REQS_PER_CONN, WARMUP_REQS);
            for (int run = 1; run <= RUNS; run++) {
                runPreAuthOps(host, port, sf, concurrency, "NOTIFICATIONS_READ", Map.of(), run);
            }
        }

        // Fetch server OPS_METRICS
        try (UnifiedSocketClient adminCli = new UnifiedSocketClient(host, port, 5000, 15000, false, 0, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
            Response login = adminCli.send("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345"));
            if (login.success()) {
                String tok = login.payload().path("token").asText();
                Response ops = adminCli.send("OPS_METRICS", tok, Map.of());
                System.out.println("\nOPS_METRICS=" + ops.payload().toString());
            }
        }
    }

    private static void measureBcrypt() {
        String hash = Passwords.encode("Demo@12345".toCharArray());
        // Warmup 3
        for (int i = 0; i < 3; i++) Passwords.matches("Demo@12345".toCharArray(), hash);
        List<Long> single = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            long t0 = System.nanoTime();
            Passwords.matches("Demo@12345".toCharArray(), hash);
            single.add((System.nanoTime() - t0) / 1_000_000L);
        }
        printStats("COMPONENT_BCRYPT_COST12_SINGLE", single, 0, 0);
    }

    private static void measureJdbcConnectAndQuery(String url, String user, String pass) throws Exception {
        List<Long> connectMs = new ArrayList<>();
        List<Long> queryMs = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            long t0 = System.nanoTime();
            try (Connection c = DriverManager.getConnection(url, user, pass)) {
                long t1 = System.nanoTime();
                if (i >= 6) connectMs.add((t1 - t0) / 1_000_000L);
                try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM tai_khoan");
                     ResultSet rs = ps.executeQuery()) {
                    rs.next();
                }
                long t2 = System.nanoTime();
                if (i >= 6) queryMs.add((t2 - t1) / 1_000_000L);
            }
        }
        printStats("COMPONENT_DRIVERMANAGER_CONNECT", connectMs, 0, 0);
        printStats("COMPONENT_MYSQL_SELECT_ON_OPEN_CONN", queryMs, 0, 0);
    }

    /**
     * Opens 40 persistent idle connections, then sends a PING on the 40th connection.
     * If UnifiedSocketServer has corePoolSize=32 + ArrayBlockingQueue(128), connections 33..40
     * will block in the queue until earlier connections close (so PING times out or stalls!).
     */
    private static void measureSocketQueueWait(String host, int port, SocketFactory sf) {
        List<UnifiedSocketClient> held = new ArrayList<>();
        int openedOk = 0;
        int queueBlocked = 0;
        List<Long> pingLatencies = new ArrayList<>();
        try {
            for (int i = 0; i < 40; i++) {
                long t0 = System.nanoTime();
                try {
                    UnifiedSocketClient cli = new UnifiedSocketClient(host, port, 3000, 3000, false, 0, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
                    Response r = cli.send("PING", "", Map.of());
                    long ms = (System.nanoTime() - t0) / 1_000_000L;
                    if (r.success()) {
                        openedOk++;
                        pingLatencies.add(ms);
                        held.add(cli);
                    } else {
                        queueBlocked++;
                        cli.close();
                    }
                } catch (Exception e) {
                    queueBlocked++;
                }
            }
        } finally {
            for (UnifiedSocketClient c : held) {
                try { c.close(); } catch (Exception ignored) {}
            }
        }
        System.out.printf("COMPONENT_SOCKET_PERSISTENT_40_PROBE openedOk=%d blockedOrTimeout=%d%n", openedOk, queueBlocked);
        if (!pingLatencies.isEmpty()) {
            printStats("COMPONENT_SOCKET_PING_OPENED", pingLatencies, queueBlocked, 0);
        }
    }

    private static void runLoginBurst(String host, int port, SocketFactory sf, int concurrency, int run) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch ready = new CountDownLatch(concurrency);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(concurrency);
        List<Long> latencies = Collections.synchronizedList(new ArrayList<>(concurrency));
        AtomicInteger errs = new AtomicInteger();

        for (int i = 0; i < concurrency; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    String user = USERS[idx % USERS.length];
                    long t0 = System.nanoTime();
                    try (UnifiedSocketClient cli = new UnifiedSocketClient(host, port, 10000, 20000, false, 0, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                        Response r = cli.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345"));
                        long ms = (System.nanoTime() - t0) / 1_000_000L;
                        if (r.success()) latencies.add(ms); else errs.incrementAndGet();
                    }
                } catch (Exception e) {
                    errs.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await();
        long w0 = System.nanoTime();
        start.countDown();
        done.await();
        long wallMs = Math.max(1L, (System.nanoTime() - w0) / 1_000_000L);
        pool.shutdownNow();
        printStats("LOGIN_BURST_100_RUN" + run, latencies, errs.get(), wallMs);
    }

    private static void runPreAuthOps(String host, int port, SocketFactory sf, int concurrency,
                                      String action, Map<String, Object> payload, int run) throws Exception {
        // Step 1: Log in sequentially on a short-lived socket per user to obtain tokens, OR
        // open `concurrency` persistent sockets and authenticate each ONCE before the timed benchmark.
        // We open `concurrency` persistent sockets in parallel (with a 15s login timeout) to test real concurrent persistent clients!
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch loggedIn = new CountDownLatch(concurrency);
        CountDownLatch startOps = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(concurrency);

        List<Long> measuredLatencies = Collections.synchronizedList(new ArrayList<>(concurrency * (REQS_PER_CONN - WARMUP_REQS)));
        AtomicInteger loginErrs = new AtomicInteger();
        AtomicInteger opErrs = new AtomicInteger();

        for (int i = 0; i < concurrency; i++) {
            final int idx = i;
            pool.submit(() -> {
                String user = USERS[idx % USERS.length];
                try (UnifiedSocketClient cli = new UnifiedSocketClient(host, port, 8000, 12000, false, 0, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                    Response login = cli.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345"));
                    if (!login.success()) {
                        loginErrs.incrementAndGet();
                        loggedIn.countDown();
                        return;
                    }
                    String token = login.payload().path("token").asText();
                    loggedIn.countDown();
                    if (!startOps.await(30, TimeUnit.SECONDS)) {
                        opErrs.incrementAndGet();
                        return;
                    }
                    for (int r = 0; r < REQS_PER_CONN; r++) {
                        long t0 = System.nanoTime();
                        try {
                            Response resp = cli.send(action, token, payload);
                            long ms = (System.nanoTime() - t0) / 1_000_000L;
                            if (r >= WARMUP_REQS) {
                                if (resp.success()) measuredLatencies.add(ms);
                                else opErrs.incrementAndGet();
                            }
                        } catch (Exception e) {
                            if (r >= WARMUP_REQS) opErrs.incrementAndGet();
                        }
                    }
                } catch (Exception e) {
                    loginErrs.incrementAndGet();
                    loggedIn.countDown();
                } finally {
                    done.countDown();
                }
            });
        }

        boolean allLoggedIn = loggedIn.await(25, TimeUnit.SECONDS);
        long w0 = System.nanoTime();
        startOps.countDown();
        done.await(90, TimeUnit.SECONDS);
        long wallMs = Math.max(1L, (System.nanoTime() - w0) / 1_000_000L);
        pool.shutdownNow();

        System.out.printf("  [pre-auth %s c=%d run=%d] allLoggedIn=%s loginErrs=%d%n",
                action, concurrency, run, allLoggedIn, loginErrs.get());
        printStats(action + "_C" + concurrency + "_RUN" + run, measuredLatencies, opErrs.get() + loginErrs.get(), wallMs);
    }

    private static void printStats(String label, List<Long> samples, int errs, long wallMs) {
        List<Long> sorted = new ArrayList<>(samples);
        Collections.sort(sorted);
        int ok = sorted.size();
        int total = ok + errs;
        long p50 = pct(sorted, 0.50);
        long p95 = pct(sorted, 0.95);
        long p99 = pct(sorted, 0.99);
        long max = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1);
        double errPct = total == 0 ? 0.0 : (errs * 100.0 / total);
        double rps = wallMs > 0 ? (ok * 1000.0 / wallMs) : 0.0;
        System.out.printf("%s ok=%d err=%d errPct=%.2f%% wallMs=%d rps=%.1f p50Ms=%d p95Ms=%d p99Ms=%d maxMs=%d%n",
                label, ok, errs, errPct, wallMs, rps, p50, p95, p99, max);
    }

    private static long pct(List<Long> sorted, double q) {
        if (sorted.isEmpty()) return 0;
        int idx = (int) Math.min(sorted.size() - 1, Math.floor(sorted.size() * q));
        return sorted.get(idx);
    }
}
