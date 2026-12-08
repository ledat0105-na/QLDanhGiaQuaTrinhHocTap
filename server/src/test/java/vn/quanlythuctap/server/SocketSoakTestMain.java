package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.net.SocketFactory;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Long-running soak test runner: 50 persistent TLS clients alternating READ (DOSSIERS)
 * and WRITE (NOTIFICATIONS_READ) for 30 minutes, sampling OPS_METRICS every 2 minutes
 * to detect thread, heap, or DB pool leaks.
 * Args: <host> <port> <truststorePath> <truststorePassword> [durationMinutes=30] [sampleIntervalSec=120]
 */
public final class SocketSoakTestMain {
    private static final String[] USERS = {"demo01", "demo03", "demo_gv", "demo_pdt", "demo_admin"};

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 9443;
        String truststore = args.length > 2 ? args[2] : "";
        String trustpass = args.length > 3 ? args[3] : "";
        int durationMin = args.length > 4 ? Integer.parseInt(args[4]) : 30;
        int sampleSec = args.length > 5 ? Integer.parseInt(args[5]) : 120;
        int clients = 50;

        SocketFactory sf = truststore.isBlank()
                ? SocketFactory.getDefault()
                : TlsContextFactory.createClientSocketFactory(Path.of(truststore), trustpass.toCharArray(), "PKCS12", false);

        System.out.printf("SOAK_START target=%s:%d clients=%d durationMin=%d sampleSec=%d%n",
                host, port, clients, durationMin, sampleSec);

        AtomicBoolean running = new AtomicBoolean(true);
        AtomicLong readOk = new AtomicLong();
        AtomicLong writeOk = new AtomicLong();
        AtomicLong errs = new AtomicLong();

        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch ready = new CountDownLatch(clients);
        CountDownLatch done = new CountDownLatch(clients);

        for (int i = 0; i < clients; i++) {
            final int idx = i;
            pool.submit(() -> {
                String user = USERS[idx % USERS.length];
                try (UnifiedSocketClient cli = new UnifiedSocketClient(host, port, 10_000, 20_000, true, 2, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
                    Response login = cli.send("LOGIN", "", Map.of("username", user, "password", "Demo@12345"));
                    if (!login.success()) {
                        errs.incrementAndGet();
                        ready.countDown();
                        return;
                    }
                    String token = login.payload().path("token").asText();
                    ready.countDown();
                    boolean doRead = (idx % 2 == 0);
                    while (running.get()) {
                        try {
                            Response r = doRead
                                    ? cli.send("DOSSIERS", token, Map.of())
                                    : cli.send("NOTIFICATIONS_READ", token, Map.of());
                            if (r.success()) {
                                if (doRead) readOk.incrementAndGet(); else writeOk.incrementAndGet();
                            } else {
                                errs.incrementAndGet();
                            }
                        } catch (Exception e) {
                            errs.incrementAndGet();
                        }
                        doRead = !doRead;
                        try {
                            Thread.sleep(250L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                    }
                } catch (Exception e) {
                    errs.incrementAndGet();
                    ready.countDown();
                } finally {
                    done.countDown();
                }
            });
        }

        ready.await(30, TimeUnit.SECONDS);

        long startMs = System.currentTimeMillis();
        long endMs = startMs + durationMin * 60_000L;

        try (UnifiedSocketClient monitorCli = new UnifiedSocketClient(host, port, 10_000, 15_000, true, 2, sf, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES)) {
            Response adminLogin = monitorCli.send("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345"));
            String adminToken = adminLogin.payload().path("token").asText();

            sample("t=0m", monitorCli, adminToken, readOk, writeOk, errs);
            while (System.currentTimeMillis() < endMs) {
                long remaining = endMs - System.currentTimeMillis();
                Thread.sleep(Math.min(sampleSec * 1000L, Math.max(1000L, remaining)));
                long elapsedMin = Math.round((System.currentTimeMillis() - startMs) / 60_000.0);
                sample("t=" + elapsedMin + "m", monitorCli, adminToken, readOk, writeOk, errs);
            }

            running.set(false);
            done.await(30, TimeUnit.SECONDS);
            pool.shutdownNow();
            Thread.sleep(2000L);
            sample("POST_CLOSE", monitorCli, adminToken, readOk, writeOk, errs);
        }

        System.out.printf("SOAK_DONE readOk=%d writeOk=%d totalOk=%d errs=%d%n",
                readOk.get(), writeOk.get(), readOk.get() + writeOk.get(), errs.get());
    }

    private static void sample(String tag, UnifiedSocketClient cli, String token,
                               AtomicLong readOk, AtomicLong writeOk, AtomicLong errs) {
        try {
            Response resp = cli.send("OPS_METRICS", token, Map.of());
            JsonNode p = resp.payload();
            JsonNode m = p.path("metrics");
            System.out.printf(
                    "SOAK_SAMPLE tag=%s readOk=%d writeOk=%d errs=%d activeSock=%d threads=%d heapMb=%d/%d poolActive=%d poolIdle=%d permits=%d dbQueries=%d slowDb=%d%n",
                    tag, readOk.get(), writeOk.get(), errs.get(),
                    p.path("activeConnections").asInt(),
                    p.path("jvmThreadCount").asInt(),
                    p.path("jvmMemoryUsedMb").asLong(),
                    p.path("jvmMemoryMaxMb").asLong(),
                    p.path("dbPoolActiveConnections").asInt(),
                    p.path("dbPoolIdleConnections").asInt(),
                    p.path("dbPoolPermitsAvailable").asInt(),
                    m.path("totalDbQueries").asLong(),
                    m.path("slowDbQueries").asLong()
            );
            System.out.flush();
        } catch (Exception e) {
            System.out.printf("SOAK_SAMPLE tag=%s ERROR=%s%n", tag, e.getMessage());
        }
    }
}
