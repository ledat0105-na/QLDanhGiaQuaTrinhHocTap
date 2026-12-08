package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.net.Socket;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step 2d verification:
 *  - Pre-auth read timeout closes silent connections.
 *  - Per-IP and total connection limits reject excess sockets cleanly with RATE_LIMITED.
 *  - Zero worker thread leak after all connections close.
 *  - 100 concurrent persistent clients stay connected and execute requests with 0 timeouts.
 */
class SocketConnectionHardeningTest {

    @Test
    void silent250ConnectionsAreCappedTimedOutAndDoNotLeakThreads(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();

        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("conn-hardening.log"));
             UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions,
                     new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring), monitoring)
                     .withPreAuthTimeoutMs(400)
                     .withMaxConnectionsPerIp(120)) {
            int port = server.port();
            List<Socket> silentSockets = new ArrayList<>(250);
            int rateLimitedFrames = 0;

            for (int i = 0; i < 250; i++) {
                Socket s = new Socket("127.0.0.1", port);
                s.setSoTimeout(250);
                silentSockets.add(s);
                // Sockets beyond 120 should immediately receive a RATE_LIMITED rejection frame
                if (i >= 120) {
                    try {
                        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                        Response resp = ProtocolEnvelope.readFrame(in, Response.class, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
                        if (resp != null && !resp.success() && "RATE_LIMITED".equals(resp.errorCode())) {
                            rateLimitedFrames++;
                        }
                    } catch (Exception ignored) {
                        // Socket closed cleanly by server
                    }
                }
            }

            assertThat(server.activeConnectionCount()).isLessThanOrEqualTo(120);
            assertThat(rateLimitedFrames).isGreaterThan(0);

            // Wait for pre-auth timeout (400ms) to evict all silent sockets
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline && server.activeConnectionCount() > 0) {
                Thread.sleep(50);
            }
            assertThat(server.activeConnectionCount()).isEqualTo(0);

            // Legitimate client can now connect and log in cleanly
            try (UnifiedSocketClient legit = new UnifiedSocketClient("127.0.0.1", port)) {
                Response login = legit.send("LOGIN", "", Map.of("username", "demo01", "password", "Demo@12345"));
                assertThat(login.success()).isTrue();
            }

            for (Socket s : silentSockets) {
                try { s.close(); } catch (Exception ignored) {}
            }

            // Wait briefly for worker threads to return to idle (zero thread leak)
            long idleDeadline = System.currentTimeMillis() + 2000;
            while (System.currentTimeMillis() < idleDeadline && server.activeWorkerCount() > 0) {
                Thread.sleep(50);
            }
            assertThat(server.activeConnectionCount()).isEqualTo(0);
            assertThat(server.activeWorkerCount()).isEqualTo(0);
        }
    }

    @Test
    void hundredPersistentClientsOperateSimultaneouslyWithoutTimeout(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();
        String token = core.login("demo01", "Demo@12345".toCharArray()).token();

        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("c100-regression.log"));
             UnifiedSocketServer server = new UnifiedSocketServer("127.0.0.1", 0, sessions,
                     new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring), monitoring)
                     .withMaxConnectionsPerIp(150)) {
            int port = server.port();
            int n = 100;
            ExecutorService pool = Executors.newFixedThreadPool(n);
            CountDownLatch allConnected = new CountDownLatch(n);
            CountDownLatch release = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(n);
            AtomicInteger okCount = new AtomicInteger();

            for (int i = 0; i < n; i++) {
                pool.submit(() -> {
                    try (UnifiedSocketClient cli = new UnifiedSocketClient("127.0.0.1", port)) {
                        Response r1 = cli.send("ME", token, Map.of());
                        allConnected.countDown();
                        if (release.await(10, TimeUnit.SECONDS)) {
                            Response r2 = cli.send("ME", token, Map.of());
                            if (r1.success() && r2.success()) {
                                okCount.incrementAndGet();
                            }
                        }
                    } catch (Exception ignored) {
                        allConnected.countDown();
                    } finally {
                        done.countDown();
                    }
                });
            }

            assertThat(allConnected.await(15, TimeUnit.SECONDS))
                    .as("All 100 persistent clients must be served simultaneously without 32-thread queue starvation")
                    .isTrue();
            assertThat(server.activeConnectionCount()).isEqualTo(n);
            release.countDown();
            assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
            pool.shutdownNow();

            assertThat(okCount.get()).isEqualTo(n);
        }
    }
}
