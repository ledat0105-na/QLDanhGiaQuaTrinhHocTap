package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AuthHardeningConfig;
import vn.quanlythuctap.server.model.AuthHardeningService;
import vn.quanlythuctap.server.model.AuthHardeningStore;
import vn.quanlythuctap.server.model.OtpPasswordResetService;
import vn.quanlythuctap.server.model.PasswordPolicy;
import vn.quanlythuctap.server.model.SessionStore;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bộ kiểm thử tích hợp cho lớp tăng cường xác thực (Mục 1–5 + Mục 7),
 * chạy đồng nhất trên cả DemoStore (bộ nhớ) và MySQL 8.0.40 thật (Testcontainers + Flyway V1–V10).
 */
abstract class AuthHardeningTestBase {

    protected record Harness(
            RequestDispatcher dispatcher,
            MonitoringEngine monitoring,
            Path logFile,
            AtomicReference<Instant> clockRef,
            SessionStore sessionStore,
            AuthHardeningStore authStore,
            LoginRateLimiter rateLimiter
    ) implements AutoCloseable {
        @Override
        public void close() {
            monitoring.close();
        }
    }

    protected abstract WorkflowStore workflowStore();

    protected abstract AuthHardeningStore createAuthStore();

    protected abstract SessionStore createSessionStore(Clock clock);

    protected Harness createHarness(AuthHardeningConfig config) throws Exception {
        var nowRef = new AtomicReference<>(Instant.parse("2026-12-14T08:00:00Z"));
        Clock fakeClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return nowRef.get(); }
        };
        Path logFile = Files.createTempDirectory("auth-hardening-test-").resolve("monitoring-events.log");
        MonitoringEngine monitoring = new MonitoringEngine(logFile);
        SessionStore sessions = createSessionStore(fakeClock);
        AuthHardeningStore authStore = createAuthStore();
        LoginRateLimiter limiter = LoginRateLimiter.fromConfig(config, fakeClock);
        AuthHardeningService hardeningService = new AuthHardeningService(
                workflowStore(), authStore, sessions, config, fakeClock);
        InternshipController core = new InternshipController(workflowStore(), sessions, limiter);
        RequestDispatcher dispatcher = new RequestDispatcher(
                core, null, null, new ClientSessionManager(), monitoring, limiter)
                .withWorkflowServices(workflowStore(), null, null, null, null)
                .withSessionStore(sessions)
                .withAuthHardening(hardeningService)
                .withOtpResetService(new OtpPasswordResetService(workflowStore(), fakeClock));
        return new Harness(dispatcher, monitoring, logFile, nowRef, sessions, authStore, limiter);
    }

    protected static Response call(RequestDispatcher d, String ip, String action, String token, Object payload) {
        JsonNode node = payload == null ? null : ProtocolEnvelope.mapper().valueToTree(payload);
        Request req = new Request("req-" + UUID.randomUUID().toString().substring(0, 8),
                ProtocolEnvelope.PROTOCOL_VERSION, action, token == null ? "" : token, node);
        return d.dispatch("client-" + ip, ip, req);
    }

    protected static Response login(RequestDispatcher d, String ip, String username, String password) {
        return call(d, ip, "LOGIN", "", Map.of("username", username, "password", password));
    }

    protected static long createUser(RequestDispatcher d, String adminToken, String username, String password, String role) {
        Response res = call(d, "127.0.0.1", "ACCOUNT_CREATE", adminToken, Map.of(
                "username", username,
                "password", password,
                "fullName", "Người dùng " + username,
                "email", username + "@example.invalid",
                "role", role
        ));
        assertThat(res.success()).as("ACCOUNT_CREATE %s: %s", username, res.message()).isTrue();
        return res.payload().path("id").asLong();
    }

    @Test
    void demoModePreservesExistingDemoAccountsWithoutForcedPasswordChange() throws Exception {
        try (Harness h = createHarness(AuthHardeningConfig.demoDefaults())) {
            for (String user : List.of("demo01", "demo_pdt")) {
                Response res = login(h.dispatcher(), "127.0.0.1", user, "Demo@12345");
                assertThat(res.success()).isTrue();
                assertThat(res.payload().path("mustChangePassword").asBoolean()).isFalse();
                assertThat(res.payload().path("restrictedSession").asBoolean()).isFalse();

                String token = res.payload().path("token").asText();
                Response dossiers = call(h.dispatcher(), "127.0.0.1", "DOSSIERS", token, null);
                assertThat(dossiers.success()).isTrue();
            }
        }
    }

    @Test
    void productionEnforcesPolicyAndRestrictedSessionUntilPasswordChanged() throws Exception {
        try (Harness h = createHarness(AuthHardeningConfig.productionDefaults())) {
            // Admin demo đăng nhập trong production vẫn dùng Demo@12345 -> bị ép đổi ở phiên hạn chế
            Response demo02Login = login(h.dispatcher(), "127.0.0.1", "demo02", "Demo@12345");
            assertThat(demo02Login.success()).isTrue();
            assertThat(demo02Login.payload().path("mustChangePassword").asBoolean()).isTrue();
            assertThat(demo02Login.payload().path("restrictedSession").asBoolean()).isTrue();
            String demo02Restricted = demo02Login.payload().path("token").asText();
            Response blockedBiz = call(h.dispatcher(), "127.0.0.1", "DOSSIERS", demo02Restricted, null);
            assertThat(blockedBiz.success()).isFalse();
            assertThat(blockedBiz.errorCode()).isEqualTo(ErrorCode.FORBIDDEN.name());

            // Đăng xuất từ phiên hạn chế vẫn được phép
            Response logoutRes = call(h.dispatcher(), "127.0.0.1", "LOGOUT", demo02Restricted, null);
            assertThat(logoutRes.success()).isTrue();
        }

        // Tạo tài khoản mới trong chế độ production (policy=true, forceChange=true)
        AuthHardeningConfig cfgNoProdDemoCheck = new AuthHardeningConfig(
                true, true, 5, 0, true, 5, 300, 60, 2, 3600, 5, 300, 300, false);
        try (Harness h = createHarness(cfgNoProdDemoCheck)) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();

            // Tạo tài khoản với mật khẩu vi phạm chính sách -> bị từ chối
            Response weakDemo = call(h.dispatcher(), "127.0.0.1", "ACCOUNT_CREATE", adminToken, Map.of(
                    "username", "ah_weak_01", "password", "Demo@12345",
                    "fullName", "Kiểm thử yếu", "email", "ah_weak_01@example.invalid", "role", "NHAN_VIEN_DAO_TAO"
            ));
            assertThat(weakDemo.success()).isFalse();
            assertThat(weakDemo.errorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR.name());

            Response over72 = call(h.dispatcher(), "127.0.0.1", "ACCOUNT_CREATE", adminToken, Map.of(
                    "username", "ah_weak_02", "password", "ệồữặểờựặểờựặểờựặểờựặểờựặểờựặểờ",
                    "fullName", "Kiểm thử UTF8", "email", "ah_weak_02@example.invalid", "role", "NHAN_VIEN_DAO_TAO"
            ));
            assertThat(over72.success()).isFalse();
            assertThat(over72.message()).contains("72 byte UTF-8");

            // Tạo tài khoản hợp lệ -> tự động gắn cờ must_change_password = true
            String u = "ah_force_" + UUID.randomUUID().toString().substring(0, 6);
            String initialPwd = "cay-xanh-bong-mat-mua-he";
            createUser(h.dispatcher(), adminToken, u, initialPwd, "NHAN_VIEN_DAO_TAO");

            Response firstLogin = login(h.dispatcher(), "10.1.0.5", u, initialPwd);
            assertThat(firstLogin.success()).isTrue();
            assertThat(firstLogin.payload().path("mustChangePassword").asBoolean()).isTrue();
            assertThat(firstLogin.payload().path("restrictedSession").asBoolean()).isTrue();
            String token = firstLogin.payload().path("token").asText();

            // Phiên hạn chế bị chặn gọi mọi action nghiệp vụ (DOSSIERS, ME, ROUNDS)
            assertThat(call(h.dispatcher(), "10.1.0.5", "DOSSIERS", token, null).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());
            assertThat(call(h.dispatcher(), "10.1.0.5", "ME", token, null).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());

            // Đổi mật khẩu thành công -> nâng cấp lên phiên đầy đủ
            String updatedPwd = "bien-xanh-song-vo-binh-minh";
            Response changed = call(h.dispatcher(), "10.1.0.5", "AUTH_CHANGE_PASSWORD", token,
                    Map.of("currentPassword", initialPwd, "newPassword", updatedPwd));
            assertThat(changed.success()).as("Change password failed: %s", changed.message()).isTrue();
            assertThat(changed.payload().path("restrictedSession").asBoolean()).isFalse();

            // Bây giờ gọi action nghiệp vụ thành công trên cùng phiên
            assertThat(call(h.dispatcher(), "10.1.0.5", "DOSSIERS", token, null).success()).isTrue();
            assertThat(call(h.dispatcher(), "10.1.0.5", "ME", token, null).success()).isTrue();
        }
    }

    @Test
    void changePasswordChecksCurrentHistoryRevokesOtherSessionsAndNeverLogsPasswords() throws Exception {
        AuthHardeningConfig cfg = new AuthHardeningConfig(
                true, false, 5, 0, false, 5, 300, 60, 1, 60, 3, 300, 300, false);
        try (Harness h = createHarness(cfg)) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u = "ah_hist_" + UUID.randomUUID().toString().substring(0, 6);
            String p0 = "dong-song-que-huong-thang-nam";
            createUser(h.dispatcher(), adminToken, u, p0, "NHAN_VIEN_DAO_TAO");

            // Mở 2 phiên song song
            String tokenA = login(h.dispatcher(), "10.2.0.1", u, p0).payload().path("token").asText();
            String tokenB = login(h.dispatcher(), "10.2.0.2", u, p0).payload().path("token").asText();
            assertThat(call(h.dispatcher(), "10.2.0.2", "ME", tokenB, null).success()).isTrue();

            // Sai mật khẩu hiện tại bị từ chối
            Response wrongCur = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                    Map.of("currentPassword", "mat-khau-sai-hoan-toan", "newPassword", "nang-som-tren-san-truong"));
            assertThat(wrongCur.success()).isFalse();
            assertThat(wrongCur.message()).contains("hiện tại không chính xác");

            // Phiên A đổi mật khẩu p0 -> p1: thành công, thu hồi phiên B nhưng giữ phiên A
            String p1 = "nang-som-tren-san-truong-moi";
            Response ch1 = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                    Map.of("currentPassword", p0, "newPassword", p1));
            assertThat(ch1.success()).isTrue();

            Response sessionBAfter = call(h.dispatcher(), "10.2.0.2", "ME", tokenB, null);
            assertThat(sessionBAfter.success()).isFalse();
            assertThat(sessionBAfter.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED.name());
            assertThat(call(h.dispatcher(), "10.2.0.1", "ME", tokenA, null).success()).isTrue();

            // Xoay thêm 4 mật khẩu nữa -> p0..p4 nằm trong lịch sử 5 mật khẩu gần nhất, p5 là hiện tại
            String p2 = "canh-dong-lua-chin-vang-ruom";
            String p3 = "con-duong-lang-hang-tre-xanh";
            String p4 = "ngon-gio-mua-thu-mat-ruoi";
            String p5 = "tieng-chim-hot-buoi-binh-minh";
            String cur = p1;
            for (String next : List.of(p2, p3, p4, p5)) {
                h.clockRef().set(h.clockRef().get().plusSeconds(10));
                Response r = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                        Map.of("currentPassword", cur, "newPassword", next));
                assertThat(r.success()).as("Rotate %s -> %s: %s", cur, next, r.message()).isTrue();
                cur = next;
            }

            // Dùng lại bất kỳ mật khẩu nào trong p0..p5 đều bị từ chối
            for (String oldPwd : List.of(p0, p1, p2, p3, p4, p5)) {
                Response reuse = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                        Map.of("currentPassword", p5, "newPassword", oldPwd));
                assertThat(reuse.success()).as("Should reject reused password %s", oldPwd).isFalse();
                assertThat(reuse.errorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR.name());
            }

            // Rate limit riêng cho đổi mật khẩu: nhập sai hiện tại 3 lần -> lần thứ 4 bị RATE_LIMITED
            for (int i = 0; i < 3; i++) {
                Response bad = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                        Map.of("currentPassword", "sai-hien-tai-lan-" + i, "newPassword", "bau-troi-trong-xanh-mua-xuan"));
                assertThat(bad.success()).isFalse();
            }
            Response limited = call(h.dispatcher(), "10.2.0.1", "AUTH_CHANGE_PASSWORD", tokenA,
                    Map.of("currentPassword", p5, "newPassword", "bau-troi-trong-xanh-mua-xuan"));
            assertThat(limited.success()).isFalse();
            assertThat(limited.errorCode()).isEqualTo(ErrorCode.RATE_LIMITED.name());

            // Đợi worker ghi log và kiểm tra audit log KHÔNG chứa mật khẩu
            Thread.sleep(200);
            String diskLog = Files.exists(h.logFile()) ? Files.readString(h.logFile(), StandardCharsets.UTF_8) : "";
            assertThat(diskLog).contains("AUTH_CHANGE_PASSWORD");
            for (String secret : List.of(p0, p1, p2, p3, p4, p5)) {
                assertThat(diskLog).doesNotContain(secret);
            }
        }
    }

    @Test
    void passwordMaxAgeDaysTriggersForcedChangeAfterExpiration() throws Exception {
        AuthHardeningConfig cfg = new AuthHardeningConfig(
                true, true, 5, 30, false, 5, 300, 60, 1, 60, 5, 300, 300, false);
        try (Harness h = createHarness(cfg)) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u = "ah_age_" + UUID.randomUUID().toString().substring(0, 6);
            String p0 = "trang-ram-thang-tam-sang-qua";
            String p1 = "mua-xuan-hoa-dao-no-ro-khap";
            createUser(h.dispatcher(), adminToken, u, p0, "NHAN_VIEN_DAO_TAO");

            // Đổi mật khẩu lần đầu ở ngày 0
            String t0 = login(h.dispatcher(), "10.3.0.1", u, p0).payload().path("token").asText();
            assertThat(call(h.dispatcher(), "10.3.0.1", "AUTH_CHANGE_PASSWORD", t0,
                    Map.of("currentPassword", p0, "newPassword", p1)).success()).isTrue();

            // Ngày +15: chưa hết hạn
            h.clockRef().set(h.clockRef().get().plusSeconds(15L * 86400L));
            Response okLogin = login(h.dispatcher(), "10.3.0.1", u, p1);
            assertThat(okLogin.success()).isTrue();
            assertThat(okLogin.payload().path("mustChangePassword").asBoolean()).isFalse();

            // Ngày +31: vượt quá PASSWORD_MAX_AGE_DAYS=30 -> tự động vào phiên hạn chế
            h.clockRef().set(h.clockRef().get().plusSeconds(16L * 86400L));
            Response expiredLogin = login(h.dispatcher(), "10.3.0.1", u, p1);
            assertThat(expiredLogin.success()).isTrue();
            assertThat(expiredLogin.payload().path("mustChangePassword").asBoolean()).isTrue();
            assertThat(expiredLogin.payload().path("restrictedSession").asBoolean()).isTrue();
        }
    }

    @Test
    void progressiveLockoutEscalatesIsolatesByIpAndOnlyAdminCanUnlock() throws Exception {
        AuthHardeningConfig cfg = new AuthHardeningConfig(
                false, false, 5, 0, true, 3, 300, 60, 2, 180, 5, 300, 300, false);
        try (Harness h = createHarness(cfg)) {
            String ipAttacker = "198.51.100.10";
            String ipLegit = "203.0.113.20";

            // Cấp 1: 3 lần sai -> khóa 60 giây
            for (int i = 0; i < 3; i++) {
                assertThat(login(h.dispatcher(), ipAttacker, "demo03", "WrongPassword!").success()).isFalse();
            }
            Response blocked1 = login(h.dispatcher(), ipAttacker, "demo03", "Demo@12345");
            assertThat(blocked1.success()).isFalse();
            assertThat(blocked1.errorCode()).isEqualTo(ErrorCode.RATE_LIMITED.name());

            // Kẻ tấn công ở IP A KHÔNG khóa người dùng thật ở IP B
            Response legitOk = login(h.dispatcher(), ipLegit, "demo03", "Demo@12345");
            assertThat(legitOk.success()).isTrue();
            String studentToken = legitOk.payload().path("token").asText();

            // Cấp 2: qua 61s hết khóa 1 -> 3 lần sai nữa -> khóa 120 giây
            h.clockRef().set(h.clockRef().get().plusSeconds(61));
            for (int i = 0; i < 3; i++) {
                assertThat(login(h.dispatcher(), ipAttacker, "demo03", "WrongPassword!").success()).isFalse();
            }
            h.clockRef().set(h.clockRef().get().plusSeconds(100));
            assertThat(login(h.dispatcher(), ipAttacker, "demo03", "Demo@12345").errorCode())
                    .isEqualTo(ErrorCode.RATE_LIMITED.name());

            // Cấp 3: qua thêm 25s (tổng 125s > 120s) hết khóa 2 -> 3 lần sai -> khóa chạm trần 180 giây
            h.clockRef().set(h.clockRef().get().plusSeconds(25));
            for (int i = 0; i < 3; i++) {
                assertThat(login(h.dispatcher(), ipAttacker, "demo03", "WrongPassword!").success()).isFalse();
            }
            h.clockRef().set(h.clockRef().get().plusSeconds(170));
            assertThat(login(h.dispatcher(), ipAttacker, "demo03", "Demo@12345").errorCode())
                    .isEqualTo(ErrorCode.RATE_LIMITED.name());

            // Vai trò không phải QUAN_TRI bị từ chối xem / mở khóa
            assertThat(call(h.dispatcher(), ipLegit, "AUTH_LOCKED_LIST", studentToken, null).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());
            assertThat(call(h.dispatcher(), ipLegit, "AUTH_UNLOCK_ACCOUNT", studentToken,
                    Map.of("username", "demo03", "remoteIp", ipAttacker)).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());

            String giaovuToken = login(h.dispatcher(), "10.0.0.5", "demo_giaovu", "Demo@12345")
                    .payload().path("token").asText();
            assertThat(call(h.dispatcher(), "10.0.0.5", "AUTH_UNLOCK_ACCOUNT", giaovuToken,
                    Map.of("username", "demo03", "remoteIp", ipAttacker)).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());

            // QUAN_TRI xem danh sách bị khóa và mở khóa thành công
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            Response listRes = call(h.dispatcher(), "127.0.0.1", "AUTH_LOCKED_LIST", adminToken, null);
            assertThat(listRes.success()).isTrue();
            assertThat(listRes.payload().path("count").asInt()).isGreaterThanOrEqualTo(1);
            JsonNode first = listRes.payload().path("items").get(0);
            assertThat(first.path("username").asText()).isEqualTo("demo03");
            assertThat(first.path("remoteIp").asText()).isEqualTo(ipAttacker);
            assertThat(first.path("lockoutCount").asInt()).isEqualTo(3);

            Response unlockRes = call(h.dispatcher(), "127.0.0.1", "AUTH_UNLOCK_ACCOUNT", adminToken,
                    Map.of("username", "demo03", "remoteIp", ipAttacker));
            assertThat(unlockRes.success()).isTrue();
            assertThat(unlockRes.payload().path("unlocked").asBoolean()).isTrue();

            // Ngay sau khi mở khóa, IP tấn công trước đó có thể đăng nhập lại với mật khẩu đúng
            Response afterUnlock = login(h.dispatcher(), ipAttacker, "demo03", "Demo@12345");
            assertThat(afterUnlock.success()).isTrue();

            Thread.sleep(150);
            String diskLog = Files.exists(h.logFile()) ? Files.readString(h.logFile(), StandardCharsets.UTF_8) : "";
            assertThat(diskLog).contains("AUTH_UNLOCK_ACCOUNT");
        }
    }

    @Test
    void adminResetPasswordGeneratesRandomOnceTempPasswordRevokesSessionsAndNeverLogsIt() throws Exception {
        try (Harness h = createHarness(AuthHardeningConfig.demoDefaults())) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u = "ah_reset_" + UUID.randomUUID().toString().substring(0, 6);
            String initial = "vuon-cay-an-trai-mien-tay";
            long targetId = createUser(h.dispatcher(), adminToken, u, initial, "NHAN_VIEN_DAO_TAO");

            // Người không phải QUAN_TRI bị từ chối
            String nonAdminToken = login(h.dispatcher(), "10.4.0.1", u, initial).payload().path("token").asText();
            Response forbidden = call(h.dispatcher(), "10.4.0.1", "AUTH_ADMIN_RESET_PASSWORD", nonAdminToken,
                    Map.of("accountId", targetId));
            assertThat(forbidden.success()).isFalse();
            assertThat(forbidden.errorCode()).isEqualTo(ErrorCode.FORBIDDEN.name());

            // QUAN_TRI đặt lại 2 lần -> sinh 2 mật khẩu tạm ngẫu nhiên khác nhau, đạt PasswordPolicy
            Response reset1 = call(h.dispatcher(), "127.0.0.1", "AUTH_ADMIN_RESET_PASSWORD", adminToken,
                    Map.of("accountId", targetId));
            assertThat(reset1.success()).isTrue();
            String temp1 = reset1.payload().path("temporaryPassword").asText();
            assertThat(temp1).hasSize(16);
            assertThat(reset1.payload().path("shownOnce").asBoolean()).isTrue();
            assertThat(reset1.payload().path("mustChangePassword").asBoolean()).isTrue();
            PasswordPolicy.validate(temp1.toCharArray(), PasswordPolicy.Context.empty());

            // Phiên cũ bị thu hồi ngay lập tức
            assertThat(call(h.dispatcher(), "10.4.0.1", "ME", nonAdminToken, null).errorCode())
                    .isEqualTo(ErrorCode.UNAUTHORIZED.name());

            Response reset2 = call(h.dispatcher(), "127.0.0.1", "AUTH_ADMIN_RESET_PASSWORD", adminToken,
                    Map.of("accountId", targetId));
            assertThat(reset2.success()).isTrue();
            String temp2 = reset2.payload().path("temporaryPassword").asText();
            assertThat(temp2).isNotEqualTo(temp1);

            // Đăng nhập bằng mật khẩu tạm -> vào phiên hạn chế -> đổi mật khẩu -> phiên đầy đủ
            Response tempLogin = login(h.dispatcher(), "10.4.0.2", u, temp2);
            assertThat(tempLogin.success()).isTrue();
            assertThat(tempLogin.payload().path("mustChangePassword").asBoolean()).isTrue();
            String tempToken = tempLogin.payload().path("token").asText();
            assertThat(call(h.dispatcher(), "10.4.0.2", "DOSSIERS", tempToken, null).errorCode())
                    .isEqualTo(ErrorCode.FORBIDDEN.name());

            String finalPwd = "con-song-chay-ra-bien-lon-2026";
            assertThat(call(h.dispatcher(), "10.4.0.2", "AUTH_CHANGE_PASSWORD", tempToken,
                    Map.of("currentPassword", temp2, "newPassword", finalPwd)).success()).isTrue();
            assertThat(call(h.dispatcher(), "10.4.0.2", "DOSSIERS", tempToken, null).success()).isTrue();

            // Audit log có sự kiện nhưng TUYỆT ĐỐI KHÔNG chứa mật khẩu tạm hay mật khẩu mới
            Thread.sleep(200);
            String diskLog = Files.exists(h.logFile()) ? Files.readString(h.logFile(), StandardCharsets.UTF_8) : "";
            assertThat(diskLog).contains("AUTH_ADMIN_RESET_PASSWORD");
            assertThat(diskLog).doesNotContain(temp1);
            assertThat(diskLog).doesNotContain(temp2);
            assertThat(diskLog).doesNotContain(finalPwd);
            boolean secretInMemory = h.monitoring().recentEvents().stream()
                    .anyMatch(e -> e.safeMetadata().toString().contains(temp1)
                            || e.safeMetadata().toString().contains(temp2));
            assertThat(secretInMemory).isFalse();
        }
    }

    @Test
    void loginInfoShowsOwnLastLoginIpTimeAndFailureCountWithoutExposingOthers() throws Exception {
        try (Harness h = createHarness(AuthHardeningConfig.demoDefaults())) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u1 = "ah_info1_" + UUID.randomUUID().toString().substring(0, 6);
            String u2 = "ah_info2_" + UUID.randomUUID().toString().substring(0, 6);
            String pwd = "tieng-trong-truong-khai-giang";
            long u1Id = createUser(h.dispatcher(), adminToken, u1, pwd, "NHAN_VIEN_DAO_TAO");
            createUser(h.dispatcher(), adminToken, u2, pwd, "NHAN_VIEN_DAO_TAO");

            // Lần 1: u1 đăng nhập thành công từ 10.20.30.1
            assertThat(login(h.dispatcher(), "10.20.30.1", u1, pwd).success()).isTrue();

            // 2 lần đăng nhập sai vào u1
            h.clockRef().set(h.clockRef().get().plusSeconds(30));
            assertThat(login(h.dispatcher(), "10.20.30.99", u1, "wrong-password-1").success()).isFalse();
            assertThat(login(h.dispatcher(), "10.20.30.99", u1, "wrong-password-2").success()).isFalse();

            // Lần 2: u1 đăng nhập từ 10.20.30.2 -> thấy IP trước đó 10.20.30.1 và 2 lần sai
            h.clockRef().set(h.clockRef().get().plusSeconds(30));
            Response second = login(h.dispatcher(), "10.20.30.2", u1, pwd);
            assertThat(second.success()).isTrue();
            assertThat(second.payload().path("lastLoginIp").asText()).isEqualTo("10.20.30.1");
            assertThat(second.payload().path("lastLoginAt").asText()).isNotBlank();
            assertThat(second.payload().path("failedSinceLastLogin").asInt()).isEqualTo(2);

            String u1Token = second.payload().path("token").asText();
            Response ownInfo = call(h.dispatcher(), "10.20.30.2", "AUTH_LOGIN_INFO", u1Token, null);
            assertThat(ownInfo.success()).isTrue();
            assertThat(ownInfo.payload().path("lastLoginIp").asText()).isEqualTo("10.20.30.1");
            assertThat(ownInfo.payload().path("failedSinceLastLogin").asInt()).isEqualTo(2);

            // u2 gọi AUTH_LOGIN_INFO (dù cố truyền accountId của u1) chỉ nhận thông tin của chính u2
            String u2Token = login(h.dispatcher(), "10.20.40.5", u2, pwd).payload().path("token").asText();
            Response u2Info = call(h.dispatcher(), "10.20.40.5", "AUTH_LOGIN_INFO", u2Token, Map.of("accountId", u1Id));
            assertThat(u2Info.success()).isTrue();
            assertThat(u2Info.payload().path("lastLoginIp").asText()).isEmpty();
            assertThat(u2Info.payload().path("failedSinceLastLogin").asInt()).isZero();

            // Lần 3: u1 đăng nhập lại -> bộ đếm sai đã về 0 và IP gần nhất là 10.20.30.2
            h.clockRef().set(h.clockRef().get().plusSeconds(30));
            Response third = login(h.dispatcher(), "10.20.30.3", u1, pwd);
            assertThat(third.success()).isTrue();
            assertThat(third.payload().path("lastLoginIp").asText()).isEqualTo("10.20.30.2");
            assertThat(third.payload().path("failedSinceLastLogin").asInt()).isZero();
        }
    }

    @Test
    void loginErrorsAreNeutralAndTimingParityHoldsBetweenMissingAndExistingUsers() throws Exception {
        AuthHardeningConfig highLimit = new AuthHardeningConfig(
                false, false, 5, 0, false, 100, 300, 60, 1, 60, 5, 300, 300, false);
        try (Harness h = createHarness(highLimit)) {
            // Warm-up JIT / BCrypt
            login(h.dispatcher(), "127.0.0.1", "demo06", "wrong-warmup");
            login(h.dispatcher(), "127.0.0.1", "khong_ton_tai_xyz", "wrong-warmup");

            int samples = 5;
            long[] existingMs = new long[samples];
            long[] missingMs = new long[samples];
            for (int i = 0; i < samples; i++) {
                long t1 = System.nanoTime();
                Response r1 = login(h.dispatcher(), "127.0.0.1", "demo06", "WrongPass#" + i);
                existingMs[i] = (System.nanoTime() - t1) / 1_000_000L;

                long t2 = System.nanoTime();
                Response r2 = login(h.dispatcher(), "127.0.0.1", "khong_ton_tai_" + i, "WrongPass#" + i);
                missingMs[i] = (System.nanoTime() - t2) / 1_000_000L;

                assertThat(r1.success()).isFalse();
                assertThat(r2.success()).isFalse();
                assertThat(r1.message()).isEqualTo("Thông tin đăng nhập không hợp lệ.");
                assertThat(r2.message()).isEqualTo(r1.message());
            }
            Arrays.sort(existingMs);
            Arrays.sort(missingMs);
            long medExisting = existingMs[samples / 2];
            long medMissing = missingMs[samples / 2];
            assertThat(medExisting).as("BCrypt must run on existing account").isGreaterThanOrEqualTo(20L);
            assertThat(medMissing).as("Dummy BCrypt hash must run on missing account").isGreaterThanOrEqualTo(20L);
            double ratio = (double) Math.max(medExisting, medMissing) / Math.max(1L, Math.min(medExisting, medMissing));
            assertThat(ratio).as("Timing parity ratio existing=%dms missing=%dms", medExisting, medMissing)
                    .isLessThanOrEqualTo(3.0);
        }
    }

    @Test
    void otpResetEnforcesPasswordPolicyAndRevokesActiveSessionsWhenEnabled() throws Exception {
        AuthHardeningConfig cfg = new AuthHardeningConfig(
                true, false, 5, 0, false, 5, 300, 60, 1, 60, 5, 300, 300, false);
        try (Harness h = createHarness(cfg)) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u = "ah_otp_" + UUID.randomUUID().toString().substring(0, 6);
            String p0 = "chieu-hoang-hon-ben-bo-ho";
            createUser(h.dispatcher(), adminToken, u, p0, "NHAN_VIEN_DAO_TAO");

            String activeToken = login(h.dispatcher(), "10.5.0.1", u, p0).payload().path("token").asText();
            Response req = call(h.dispatcher(), "10.5.0.1", "FORGOT_PASSWORD_REQUEST", "",
                    Map.of("username", u, "email", u + "@example.invalid"));
            assertThat(req.success()).isTrue();
            String otp = req.payload().path("devOtp").asText();
            String resetToken = call(h.dispatcher(), "10.5.0.1", "FORGOT_PASSWORD_VERIFY", "",
                    Map.of("username", u, "otp", otp)).payload().path("resetToken").asText();

            // Mật khẩu Demo@12345 bị chính sách từ chối
            Response badReset = call(h.dispatcher(), "10.5.0.1", "FORGOT_PASSWORD_RESET", "",
                    Map.of("username", u, "resetToken", resetToken, "newPassword", "Demo@12345"));
            assertThat(badReset.success()).isFalse();

            // Mật khẩu mạnh được chấp nhận và thu hồi toàn bộ phiên cũ
            String p1 = "ngon-nui-cao-phu-may-trang";
            Response okReset = call(h.dispatcher(), "10.5.0.1", "FORGOT_PASSWORD_RESET", "",
                    Map.of("username", u, "resetToken", resetToken, "newPassword", p1));
            assertThat(okReset.success()).as("OTP reset failed: %s", okReset.message()).isTrue();
            assertThat(call(h.dispatcher(), "10.5.0.1", "ME", activeToken, null).errorCode())
                    .isEqualTo(ErrorCode.UNAUTHORIZED.name());
        }
    }
}
