package vn.quanlythuctap.server.socket;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.DistributedUsernameGuard.Config;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class DistributedUsernameGuardTest {

    @Test
    void escalatesDelayProgressivelyAcrossMultipleIpsAndResetsAfterWindow() {
        var now = new AtomicReference<>(Instant.parse("2026-12-14T11:00:00Z"));
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        var cfg = new Config(true, 60, 3, 3, 100, 2, 350);
        var guard = new DistributedUsernameGuard(cfg, clock);

        // Nhiều lần sai từ CÙNG 1 IP -> chưa đủ ngưỡng số IP khác nhau (minDistinctIps=3)
        for (int i = 0; i < 5; i++) {
            var ev = guard.recordFailure("198.51.100.1", "demo01");
            assertThat(ev.active()).isFalse();
            assertThat(ev.delayMs()).isZero();
        }

        // Thêm 2 IP khác nhau -> tổng 3 IP khác nhau, tổng >= 3 lần sai -> kích hoạt làm chậm + cảnh báo
        var e2 = guard.recordFailure("198.51.100.2", "demo01");
        assertThat(e2.active()).isFalse();
        var e3 = guard.recordFailure("198.51.100.3", "demo01");
        assertThat(e3.active()).isTrue();
        assertThat(e3.distinctIps()).isEqualTo(3);
        assertThat(e3.shouldAlert()).isTrue();
        assertThat(e3.delayMs()).isEqualTo(200L); // 7 hits total, excess=4 -> level=1 -> 100*2=200

        // Tiếp tục sai thêm từ nhiều IP -> chạm trần 350ms
        for (int i = 4; i <= 10; i++) {
            guard.recordFailure("198.51.100." + i, "demo01");
        }
        var capped = guard.evaluateBeforeLogin("demo01");
        assertThat(capped.active()).isTrue();
        assertThat(capped.delayMs()).isEqualTo(350L);

        // Qua hết cửa sổ 60 giây -> trạng thái tự giải phóng
        now.set(now.get().plusSeconds(65));
        assertThat(guard.evaluateBeforeLogin("demo01").active()).isFalse();
    }

    @Test
    void distributedAttackSlowsAndAuditsWithoutLeakingAccountExistenceOrLockingLegitUser() throws Exception {
        var store = new DemoStore();
        Path logFile = Files.createTempDirectory("dist-guard-").resolve("mon.log");
        var monitoring = new MonitoringEngine(logFile);
        var distCfg = new Config(true, 300, 3, 3, 120, 2, 300);
        var distGuard = new DistributedUsernameGuard(distCfg);
        var dispatcher = new RequestDispatcher(
                new InternshipController(store), null, null,
                new ClientSessionManager(), monitoring,
                new LoginRateLimiter(10, 60_000, 60_000))
                .withWorkflowServices(store, null, null, null, null)
                .withDistributedUsernameGuard(distGuard);

        try {
            // Tấn công phân tán từ 3 IP khác nhau vào CẢ tài khoản tồn tại (demo01) và không tồn tại (ghost_user_404)
            String[] attackerIps = {"198.51.100.11", "198.51.100.12", "198.51.100.13"};
            for (String ip : attackerIps) {
                Response rReal = login(dispatcher, ip, "demo01", "WrongPass#99");
                Response rGhost = login(dispatcher, ip, "ghost_user_404", "WrongPass#99");
                assertThat(rReal.success()).isFalse();
                assertThat(rGhost.success()).isFalse();
                assertThat(rGhost.message()).isEqualTo(rReal.message());
            }

            // Cả tài khoản tồn tại lẫn không tồn tại đều bị kích hoạt độ trễ y hệt nhau (không làm lộ tồn tại)
            assertThat(distGuard.evaluateBeforeLogin("demo01").active()).isTrue();
            assertThat(distGuard.evaluateBeforeLogin("ghost_user_404").active()).isTrue();
            assertThat(distGuard.evaluateBeforeLogin("ghost_user_404").delayMs())
                    .isEqualTo(distGuard.evaluateBeforeLogin("demo01").delayMs());

            // Người dùng thật ở IP sạch 203.0.113.50 nhập ĐÚNG mật khẩu vẫn ĐĂNG NHẬP THÀNH CÔNG (chỉ bị trễ >= 120ms)
            long startNs = System.nanoTime();
            Response legit = login(dispatcher, "203.0.113.50", "demo01", "Demo@12345");
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
            assertThat(legit.success()).as("Legitimate user must NOT be hard-locked: %s", legit.message()).isTrue();
            assertThat(elapsedMs).as("Expected progressive slowdown >= 100ms").isGreaterThanOrEqualTo(100L);

            // Kiểm tra cảnh báo audit log được ghi nhận cho cuộc tấn công phân tán
            Thread.sleep(200);
            String diskLog = Files.exists(logFile) ? Files.readString(logFile, StandardCharsets.UTF_8) : "";
            assertThat(diskLog).contains("DISTRIBUTED_LOGIN_ATTACK_WARN");
            assertThat(diskLog).contains("distinctIps=3");
        } finally {
            monitoring.close();
        }
    }

    @Test
    void threeHundredDistributedFloodRequestsNeverStarveOtherUsersOrExceedThreadBudgetAndRealUserStillLogsIn()
            throws Exception {
        var store = new DemoStore();
        var logFile = Files.createTempDirectory("dist-flood-300-").resolve("mon.log");
        var monitoring = new MonitoringEngine(logFile);
        var sm = new ClientSessionManager();
        var trusted = java.util.Set.of("127.0.0.1");
        int maxWorkers = 60;
        var distCfg = new Config(true, 300, 3, 3, 150, 2, 400, 8, 4);
        var distGuard = new DistributedUsernameGuard(distCfg);
        var dispatcher = new RequestDispatcher(
                new InternshipController(store, new vn.quanlythuctap.server.model.InMemorySessionStore(),
                        new LoginRateLimiter(10, 60_000, 60_000)),
                null, null, sm, monitoring, new LoginRateLimiter(10, 60_000, 60_000))
                .withWorkflowServices(store, null, null, null, null)
                .withDistributedUsernameGuard(distGuard)
                .withTrustedProxies(trusted);

        try (var server = new UnifiedSocketServer("127.0.0.1", 0, maxWorkers, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, javax.net.ServerSocketFactory.getDefault(),
                sm, dispatcher, monitoring)
                .withMaxConnectionsPerIp(120)
                .withTrustedProxies(trusted)) {

            int totalFlood = 300;
            int attackerThreads = 24;
            var floodPool = java.util.concurrent.Executors.newFixedThreadPool(attackerThreads);
            var nextIp = new java.util.concurrent.atomic.AtomicInteger(0);
            var completed = new java.util.concurrent.atomic.AtomicInteger(0);
            var fastBusyRejects = new java.util.concurrent.atomic.AtomicInteger(0);
            var maxObservedWorkers = new java.util.concurrent.atomic.AtomicInteger(0);
            var maxObservedDelays = new java.util.concurrent.atomic.AtomicInteger(0);
            var attackStarted = new java.util.concurrent.CountDownLatch(1);
            var allDone = new java.util.concurrent.CountDownLatch(attackerThreads);

            // Kích hoạt trạng thái bị tấn công phân tán cho demo01 bằng 3 IP đầu tiên
            try (var seedClient = new vn.quanlythuctap.api.socket.UnifiedSocketClient("127.0.0.1", server.port())) {
                seedClient.connect();
                for (int s = 1; s <= 3; s++) {
                    try {
                        seedClient.send("LOGIN", "", Map.of(
                                "username", "demo01", "password", "SeedWrong#" + s,
                                "xForwardedFor", "198.51.99." + s));
                    } catch (Exception ignored) {
                    }
                }
            }
            assertThat(distGuard.evaluateBeforeLogin("demo01").active()).isTrue();

            for (int t = 0; t < attackerThreads; t++) {
                floodPool.submit(() -> {
                    try (var client = new vn.quanlythuctap.api.socket.UnifiedSocketClient("127.0.0.1", server.port())) {
                        client.connect();
                        attackStarted.countDown();
                        while (true) {
                            int idx = nextIp.getAndIncrement();
                            if (idx >= totalFlood) break;
                            String spoofIp = "198.51." + ((idx / 250) + 1) + "." + ((idx % 250) + 1);
                            maxObservedWorkers.accumulateAndGet(server.activeWorkerCount(), Math::max);
                            maxObservedDelays.accumulateAndGet(distGuard.activeDelayCount(), Math::max);
                            try {
                                client.send("LOGIN", "", Map.of(
                                        "username", "demo01",
                                        "password", "FloodWrong#" + idx,
                                        "xForwardedFor", spoofIp));
                            } catch (vn.quanlythuctap.api.BusinessException be) {
                                if (be.getMessage() != null && be.getMessage().contains("Hệ thống đang bận")) {
                                    fastBusyRejects.incrementAndGet();
                                }
                            } catch (Exception ignored) {
                            } finally {
                                completed.incrementAndGet();
                            }
                        }
                    } catch (Exception ignored) {
                    } finally {
                        allDone.countDown();
                    }
                });
            }

            assertThat(attackStarted.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            Thread.sleep(50);

            // Trong lúc 300 yêu cầu đang dội vào demo01, người dùng khác (demo02) vẫn đăng nhập mượt trong thời gian hợp lý
            long maxOtherUserMs = 0L;
            try (var innocentClient = new vn.quanlythuctap.api.socket.UnifiedSocketClient("127.0.0.1", server.port())) {
                innocentClient.connect();
                for (int k = 0; k < 3; k++) {
                    long t0 = System.nanoTime();
                    var resp = innocentClient.send("LOGIN", "", Map.of(
                            "username", "demo02",
                            "password", "Demo@12345",
                            "xForwardedFor", "203.0.113." + (10 + k)));
                    long elapsed = (System.nanoTime() - t0) / 1_000_000L;
                    maxOtherUserMs = Math.max(maxOtherUserMs, elapsed);
                    assertThat(resp.success()).isTrue();
                    assertThat(resp.payload().path("loginDelayed").asBoolean()).isFalse();
                }
            }
            assertThat(maxOtherUserMs).as("Other username login must stay fast under 300-req attack").isLessThan(4000L);

            assertThat(allDone.await(60, java.util.concurrent.TimeUnit.SECONDS))
                    .as("All 300 flood requests must finish cleanly without hanging").isTrue();
            floodPool.shutdownNow();

            assertThat(completed.get()).isEqualTo(totalFlood);
            assertThat(fastBusyRejects.get()).as("Excess concurrent delays must fail fast with busy message")
                    .isGreaterThan(0);
            assertThat(maxObservedWorkers.get()).as("Worker count must never exceed pool budget")
                    .isLessThanOrEqualTo(maxWorkers);
            assertThat(maxObservedDelays.get()).as("Concurrent delays per attacked user must stay <= 4")
                    .isLessThanOrEqualTo(distCfg.maxConcurrentDelaysPerUser());
            assertThat(distGuard.activeDelayCount()).as("All delay leases must be released").isZero();

            // Người dùng THẬT của username đang bị tấn công (demo01) vẫn đăng nhập ĐƯỢC (chỉ chậm hơn)
            try (var legitVictimClient = new vn.quanlythuctap.api.socket.UnifiedSocketClient("127.0.0.1", server.port())) {
                legitVictimClient.connect();
                long t0 = System.nanoTime();
                var resp = legitVictimClient.send("LOGIN", "", Map.of(
                        "username", "demo01",
                        "password", "Demo@12345",
                        "xForwardedFor", "203.0.113.50"));
                long elapsed = (System.nanoTime() - t0) / 1_000_000L;
                assertThat(resp.success()).as("Legitimate user of attacked username must still log in").isTrue();
                assertThat(resp.payload().path("loginDelayed").asBoolean()).isTrue();
                assertThat(resp.payload().path("loginDelayMs").asLong()).isGreaterThanOrEqualTo(150L);
                assertThat(elapsed).isGreaterThanOrEqualTo(150L);
                System.out.printf("FLOOD_300_RESULT: completed=%d fastBusyRejects=%d maxWorkers=%d/%d maxDelays=%d/%d otherUserMaxMs=%dms victimLegitMs=%dms%n",
                        completed.get(), fastBusyRejects.get(), maxObservedWorkers.get(), maxWorkers,
                        maxObservedDelays.get(), distCfg.maxConcurrentDelaysPerUser(), maxOtherUserMs, elapsed);
            }
        } finally {
            monitoring.close();
        }
    }

    private static Response login(RequestDispatcher d, String ip, String username, String password) {
        var node = ProtocolEnvelope.mapper().valueToTree(Map.of("username", username, "password", password));
        var req = new Request("dist-" + UUID.randomUUID().toString().substring(0, 8),
                ProtocolEnvelope.PROTOCOL_VERSION, "LOGIN", "", node);
        return d.dispatch("c-" + ip, ip, req);
    }
}
