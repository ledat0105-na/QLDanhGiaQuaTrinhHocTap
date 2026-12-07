package vn.quanlythuctap.server;

import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.net.SocketFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight load benchmark runner against a live Unified TLS Socket Server (9443) + MySQL 8.
 * Args: <host> <port> <truststorePath> <truststorePassword>
 */
public final class SocketLoadBenchMain {
    private static final String[] USERS = {"demo01", "demo03", "demo_gv", "demo_pdt", "demo_admin"};

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 9443;
        String truststore = args.length > 2 ? args[2] : "";
        String trustpass = args.length > 3 ? args[3] : "";

        SocketFactory sf = truststore.isBlank()
                ? SocketFactory.getDefault()
                : TlsContextFactory.createClientSocketFactory(Path.of(truststore), trustpass.toCharArray(), "PKCS12", false);

        System.out.printf("SocketLoadBench target=%s:%d tls=%s%n", host, port, !truststore.isBlank());
        for (int concurrency : new int[]{10, 50, 100}) {
            runTier(host, port, sf, concurrency);
        }

        // Fetch server OPS_METRICS as admin
        try (UnifiedSocketClient adminCli = new UnifiedSocketClient(host, port, 5000, 15000, false, 0, sf, vn.quanlythuctap.api.socket.ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
            Response login = adminCli.send("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345"));
            if (login.success()) {
                String tok = login.payload().path("token").asText();
                Response ops = adminCli.send("OPS_METRICS", tok, Map.of());
                System.out.println("OPS_METRICS=" + ops.payload().toString());
            }
        }
    }

    private static void runTier(String host, int port, SocketFactory sf, int concurrency) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(concurrency);
        CountDownLatch ready = new CountDownLatch(concurrency);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(concurrency);

        List<Long> latenciesMs = Collections.synchronizedList(new ArrayList<>(concurrency * 4));
        AtomicInteger okCount = new AtomicInteger();
        AtomicInteger errCount = new AtomicInteger();

        for (int i = 0; i < concurrency; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    String user = USERS[idx % USERS.length];
                    try (UnifiedSocketClient cli = new UnifiedSocketClient(host, port, 10000, 20000, false, 0, sf, vn.quanlythuctap.api.socket.ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                        // 1. Login
                        long t0 = System.nanoTime();
                        Response login = cli.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345"));
                        latenciesMs.add((System.nanoTime() - t0) / 1_000_000L);
                        if (!login.success()) {
                            errCount.incrementAndGet();
                            return;
                        }
                        okCount.incrementAndGet();
                        String token = login.payload().path("token").asText();

                        // 2. Read: DOSSIERS
                        long t1 = System.nanoTime();
                        Response dossiers = cli.send("DOSSIERS", token, Map.of());
                        latenciesMs.add((System.nanoTime() - t1) / 1_000_000L);
                        if (dossiers.success()) okCount.incrementAndGet(); else errCount.incrementAndGet();

                        // 3. Read: ME
                        long t2 = System.nanoTime();
                        Response me = cli.send("ME", token, Map.of());
                        latenciesMs.add((System.nanoTime() - t2) / 1_000_000L);
                        if (me.success()) okCount.incrementAndGet(); else errCount.incrementAndGet();

                        // 4. Write: EMAIL_PREF_SET (safe idempotent state write)
                        long t3 = System.nanoTime();
                        Response pref = cli.send("EMAIL_PREF_SET", token, Map.of("optOut", false));
                        latenciesMs.add((System.nanoTime() - t3) / 1_000_000L);
                        if (pref.success()) okCount.incrementAndGet(); else errCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    errCount.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await();
        long wallStart = System.nanoTime();
        start.countDown();
        done.await();
        long wallMs = Math.max(1L, (System.nanoTime() - wallStart) / 1_000_000L);
        pool.shutdownNow();

        List<Long> sorted = new ArrayList<>(latenciesMs);
        Collections.sort(sorted);
        long p50 = sorted.isEmpty() ? 0 : sorted.get((int) (sorted.size() * 0.50));
        long p95 = sorted.isEmpty() ? 0 : sorted.get(Math.min(sorted.size() - 1, (int) (sorted.size() * 0.95)));
        long max = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1);
        int total = okCount.get() + errCount.get();
        double errPct = total == 0 ? 0.0 : (errCount.get() * 100.0 / total);
        double rps = total * 1000.0 / wallMs;

        System.out.printf("TIER concurrency=%d totalReqs=%d ok=%d err=%d errPct=%.2f%% wallMs=%d rps=%.1f p50Ms=%d p95Ms=%d maxMs=%d%n",
                concurrency, total, okCount.get(), errCount.get(), errPct, wallMs, rps, p50, p95, max);
    }
}
