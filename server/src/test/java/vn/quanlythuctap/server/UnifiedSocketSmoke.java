package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import vn.quanlythuctap.api.*;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.*;

/**
 * Comprehensive verification for the single UnifiedSocketServer:
 * 1. 4+ concurrent persistent TCP clients connected simultaneously.
 * 2. Login, session isolation, RBAC enforcement.
 * 3. Protocol hardening: magic, version, requestId matching, oversized packet rejection.
 * 4. Bidirectional binary file transfer (upload + download byte-for-byte integrity).
 * 5. Cross-module dispatch on the SAME central TCP port (Internship + VB + HAI + Catalog + Tracking + GradeApproval).
 */
public final class UnifiedSocketSmoke {
    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore();
        long dossierId = DemoWorkflowScenario.practicing(store, 1, 11);
        DemoWorkflowScenario.outline(store, dossierId, 1);

        try (ApiSmokeSupport support = new ApiSmokeSupport("demo", store)) {
            int port = support.port();
            SocketClient client = support.client;

            // 1. Health check via PING
            JsonNode ping = support.ping();
            check("UP".equals(ping.path("status").asText()), "PING status must be UP");
            check(ping.path("routes").asInt() >= 60, "Central server must register all domain routes");

            // 2. Concurrent multi-client test (>= 4 simultaneous live TCP Socket connections)
            int clientCount = 4;
            CyclicBarrier barrier = new CyclicBarrier(clientCount);
            CountDownLatch allConnected = new CountDownLatch(clientCount);
            CountDownLatch release = new CountDownLatch(1);
            ExecutorService pool = Executors.newFixedThreadPool(clientCount);
            String[] users = {"demo01", "demo_gv", "demo_pdt", "demo_ctsv"};
            List<Future<String>> futures = new ArrayList<>();
            try {
                for (int i = 0; i < clientCount; i++) {
                    final String user = users[i];
                    final int idx = i;
                    futures.add(pool.submit(() -> {
                        try (SocketClient.Connection conn = client.connect()) {
                            // Login over persistent TCP connection
                            String reqId = "concurrent-login-" + idx + "-" + UUID.randomUUID();
                            SocketRequest loginReq = new SocketRequest(reqId, "INTERNSHIP.LOGIN", null, Map.of(),
                                    SocketProtocol.JSON.valueToTree(Map.of("username", user, "password", "Demo@12345")),
                                    null, null);
                            SocketResponse loginResp = conn.send(loginReq, null).response();
                            check(loginResp.ok() && reqId.equals(loginResp.requestId()), "Concurrent login failed for " + user);
                            Session session = SocketProtocol.JSON.treeToValue(loginResp.data(), Session.class);

                            // Wait until all 4 clients are connected simultaneously!
                            allConnected.countDown();
                            barrier.await(10, TimeUnit.SECONDS);
                            check(support.server.activeClients() >= clientCount,
                                    "Expected at least " + clientCount + " active TCP clients, saw " + support.server.activeClients());

                            // Execute multiple sequential requests on the SAME open TCP socket
                            SocketResponse meResp = conn.command("READ", "/api/auth/me", session.token(), null, null).response();
                            check(meResp.ok() && session.role().equals(meResp.data().path("role").asText()),
                                    "Role mismatch on concurrent connection for " + user);

                            SocketResponse dossiersResp = conn.call("INTERNSHIP.DOSSIERS", session.token(), Map.of(), null).response();
                            check(dossiersResp.ok(), "Dossiers query failed on concurrent connection for " + user);

                            release.await(10, TimeUnit.SECONDS);
                            return session.token();
                        }
                    }));
                }
                check(allConnected.await(10, TimeUnit.SECONDS), "Not all 4 clients connected in time");
                release.countDown();
                List<String> tokens = new ArrayList<>();
                for (Future<String> f : futures) tokens.add(f.get(15, TimeUnit.SECONDS));
                check(tokens.size() == clientCount && new HashSet<>(tokens).size() == clientCount,
                        "Each concurrent client must get a distinct session token");
            } finally {
                pool.shutdownNow();
            }

            // 3. Bidirectional binary file transfer (Upload -> List -> Download -> Byte-for-byte equality)
            String studentToken = support.login("demo01");
            String outsiderToken = support.login("demo02");
            byte[] payload = new byte[512 * 1024]; // 512 KB binary file
            new SecureRandom().nextBytes(payload);
            String assetRef = support.uploadBytes("/api/minh-chung/ho-so/" + dossierId, studentToken,
                    "BAO_CAO", "bao-cao-thuc-tap.bin", payload);
            check(assetRef.startsWith("asset:"), "Upload did not return asset reference");
            String uuid = assetRef.substring("asset:".length());

            JsonNode assets = support.get("/api/minh-chung/ho-so/" + dossierId, studentToken);
            boolean foundAsset = false;
            for (JsonNode a : assets) {
                if (uuid.equals(a.path("id").asText()) && a.path("size").asLong() == payload.length) {
                    foundAsset = true;
                }
            }
            check(foundAsset, "Uploaded file metadata missing from asset list");

            byte[] downloaded = support.download("/api/minh-chung/ho-so/" + dossierId + "/" + uuid, studentToken);
            check(Arrays.equals(payload, downloaded), "Downloaded file bytes differ from uploaded bytes!");

            // Unauthorized download by another student must be blocked
            ApiSmokeSupport.Reply unauthorizedDownload = support.request("GET",
                    "/api/minh-chung/ho-so/" + dossierId + "/" + uuid, outsiderToken, null);
            check(unauthorizedDownload.statusCode() == 400 || unauthorizedDownload.statusCode() == 403,
                    "Outsider was allowed to download another student's evidence file!");

            // 4. Protocol hardening tests: bad magic, bad version, oversized frame, blank requestId
            try (Socket raw = new Socket("127.0.0.1", port)) {
                raw.setSoTimeout(5000);
                DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                out.writeInt(0x47455420); // "GET " (HTTP probe must be rejected!)
                out.writeInt(1);
                out.flush();
                DataInputStream in = new DataInputStream(raw.getInputStream());
                SocketResponse err = SocketProtocol.readResponse(in).response();
                check(!err.ok() && err.code() == 400, "HTTP/bad-magic probe must be rejected with 400");
            }
            try (Socket raw = new Socket("127.0.0.1", port)) {
                raw.setSoTimeout(5000);
                DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                out.writeInt(SocketProtocol.MAGIC);
                out.writeInt(999); // unsupported protocol version
                out.flush();
                DataInputStream in = new DataInputStream(raw.getInputStream());
                SocketResponse err = SocketProtocol.readResponse(in).response();
                check(!err.ok() && err.code() == 400, "Unsupported protocol version must be rejected");
            }
            try (Socket raw = new Socket("127.0.0.1", port)) {
                raw.setSoTimeout(5000);
                DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                out.writeInt(SocketProtocol.MAGIC);
                out.writeInt(SocketProtocol.VERSION);
                out.writeInt(SocketProtocol.MAX_JSON_BYTES + 1); // oversized JSON length
                out.flush();
                DataInputStream in = new DataInputStream(raw.getInputStream());
                SocketResponse err = SocketProtocol.readResponse(in).response();
                check(!err.ok() && err.code() == 400, "Oversized JSON frame must be rejected before allocation");
            }
            try (Socket raw = new Socket("127.0.0.1", port)) {
                raw.setSoTimeout(5000);
                DataOutputStream out = new DataOutputStream(raw.getOutputStream());
                byte[] badJson = "{\"requestId\":\"\",\"action\":\"PING\"}".getBytes(StandardCharsets.UTF_8);
                out.writeInt(SocketProtocol.MAGIC);
                out.writeInt(SocketProtocol.VERSION);
                out.writeInt(badJson.length);
                out.write(badJson);
                out.writeInt(0);
                out.flush();
                DataInputStream in = new DataInputStream(raw.getInputStream());
                SocketResponse err = SocketProtocol.readResponse(in).response();
                check(!err.ok() && err.code() == 400, "Blank requestId must be rejected");
            }

            // 5. Cross-module verification on the SAME central port (VB + HAI + Catalog + Tracking + GradeApproval)
            DocumentSocketClient docClient = new DocumentSocketClient("127.0.0.1", port);
            GradeSocketClient gradeClient = new GradeSocketClient("127.0.0.1", port);
            InternshipSocketClient mainClient = new InternshipSocketClient("127.0.0.1", port);

            Session gvSession = mainClient.login("demo_gv", "Demo@12345".toCharArray());
            check(docClient.templates(gvSession.token()).size() == 3, "VB templates on unified port failed");
            check(gradeClient.groups(gvSession.token()).size() == 1, "HAI groups on unified port failed");
            check(support.get("/api/hoc-ky", gvSession.token()).size() >= 1, "Academic catalog on unified port failed");
            check(support.get("/api/tracking/progress", gvSession.token()).has("items"), "Tracking on unified port failed");
            check(support.get("/api/duyet-cong-bo/hang-cho", gvSession.token()).size() >= 1, "Grade approval on unified port failed");

            // AUDIT-03: CLI port=0 must be rejected (1..65535 only)
            try {
                ServerConfig.load(new String[]{"127.0.0.1", "0"});
                throw new AssertionError("AUDIT-03: CLI port=0 must be rejected");
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("1 đến 65535"), "Unexpected message for port=0");
            }

            // AUDIT-02: Missing required @SocketBody must be rejected centrally with 400
            SocketResponse missingBody = client.command("CREATE", "/api/rounds", gvSession.token(), null, null).response();
            check(!missingBody.ok() && missingBody.code() == 400
                    && missingBody.message().contains("Thiếu dữ liệu yêu cầu"),
                    "AUDIT-02: required @SocketBody null payload must return 400 from SocketDispatcher");

            // 6. AUDIT-04 regression: 24 idle persistent sockets + 8 active concurrent clients (32 total = maxWorkers)
            List<Socket> idleSockets = new ArrayList<>();
            ExecutorService burstPool = Executors.newFixedThreadPool(8);
            try {
                for (int i = 0; i < 24; i++) {
                    idleSockets.add(new Socket("127.0.0.1", port));
                }
                Thread.sleep(150);
                long burstStart = System.currentTimeMillis();
                List<Future<Long>> burstFutures = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    final int idx = i;
                    burstFutures.add(burstPool.submit(() -> {
                        long t = System.currentTimeMillis();
                        String reqId = "audit04-burst-" + idx;
                        SocketResponse r = client.send(
                                new SocketRequest(reqId, "PING", null, Map.of(), null, null, null), null).response();
                        check(r.ok() && reqId.equals(r.requestId()), "Burst client #" + idx + " failed");
                        return System.currentTimeMillis() - t;
                    }));
                }
                long maxLatency = 0;
                for (Future<Long> f : burstFutures) {
                    maxLatency = Math.max(maxLatency, f.get(5, TimeUnit.SECONDS));
                }
                long burstTotal = System.currentTimeMillis() - burstStart;
                check(maxLatency < 1500, "AUDIT-04 regression: clients #25..#32 starved (" + maxLatency + "ms)");
                for (Socket s : idleSockets) try { s.close(); } catch (IOException ignored) {}
                Thread.sleep(150);
                SocketResponse afterRecovery = client.call("PING", null, Map.of(), null).response();
                check(afterRecovery.ok() && afterRecovery.data().path("activeClients").asInt() <= 2,
                        "Server failed to recover active client count after closing 24 idle sockets");
                System.out.println("PASS AUDIT-04 CONCURRENCY: 24 idle + 8 active (32 concurrent), maxLatency="
                        + maxLatency + "ms, total=" + burstTotal + "ms, recovery OK.");
            } finally {
                for (Socket s : idleSockets) try { s.close(); } catch (IOException ignored) {}
                burstPool.shutdownNow();
            }

            System.out.println("PASS UNIFIED SOCKET SMOKE: 32 concurrent clients, requestId & framing hardening, "
                    + "512KB bidirectional upload/download integrity, and all subsystems unified on 1 TCP Socket port.");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
