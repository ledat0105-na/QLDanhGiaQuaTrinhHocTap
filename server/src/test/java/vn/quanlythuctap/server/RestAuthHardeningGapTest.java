package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.AcademicManagementController;
import vn.quanlythuctap.server.controller.ApiExceptionHandler;
import vn.quanlythuctap.server.controller.AuthApiController;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AuthHardeningConfig;
import vn.quanlythuctap.server.model.AuthHardeningService;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoAuthHardeningStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Kiểm thử đo đạc thực tế khoảng hở bảo mật của kênh REST hiện có (KHÔNG sửa @RestController):
 * đo (a) tài khoản đang bật must_change_password, (b) mật khẩu yếu / >72 byte UTF-8,
 * và (c) tài khoản đang bị khóa lũy tiến ở socket.
 * Kết quả thật được ghi vào {@code docs/AUTH_HARDENING.md} mục "Khoảng hở REST".
 */
class RestAuthHardeningGapTest {
    private static final ObjectMapper JSON = ProtocolEnvelope.mapper();

    private static Response socketCall(RequestDispatcher d, String ip, String action, String token, Object payload) {
        var node = payload == null ? null : JSON.valueToTree(payload);
        var req = new Request("gap-" + UUID.randomUUID().toString().substring(0, 8),
                ProtocolEnvelope.PROTOCOL_VERSION, action, token == null ? "" : token, node);
        return d.dispatch("c-" + ip, ip, req);
    }

    @Test
    void measuresRealRestGapsForMustChangePasswordWeakPasswordsAndProgressiveLockout() throws Exception {
        var catalog = new DemoAcademicCatalogStore();
        var store = new DemoStore(catalog);
        var sessions = new InMemorySessionStore();
        var authStore = new DemoAuthHardeningStore();
        var nowRef = new AtomicReference<>(Instant.parse("2026-12-14T10:00:00Z"));
        Clock fakeClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return nowRef.get(); }
        };

        // Cấu hình Socket hardening ở chế độ chặt (chính sách mật khẩu + ép đổi + khóa lũy tiến)
        var hardeningCfg = new AuthHardeningConfig(
                true, true, 5, 0, true, 3, 300, 60, 2, 300, 5, 300, 300, false);
        var socketLimiter = LoginRateLimiter.fromConfig(hardeningCfg, fakeClock);
        var hardeningService = new AuthHardeningService(store, authStore, sessions, hardeningCfg, fakeClock);
        var socketCore = new InternshipController(store, sessions, socketLimiter);
        var dispatcher = new RequestDispatcher(
                socketCore, null, null, new ClientSessionManager(), SocketEventListener.NOOP, socketLimiter)
                .withWorkflowServices(store, null, null, null, null)
                .withSessionStore(sessions)
                .withAuthHardening(hardeningService);

        // Kênh REST như trong ThucTapApplication: dùng InternshipController với LoginRateLimiter mặc định riêng biệt
        var restLimiter = new LoginRateLimiter(5, 5 * 60 * 1000L, 5 * 60 * 1000L, 1, 5 * 60 * 1000L, fakeClock);
        var restCore = new InternshipController(store, sessions, restLimiter);
        var authApi = new AuthApiController(restCore);
        var academicMgmt = new AcademicManagementController(store, catalog, restCore);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(authApi, academicMgmt)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();

        // === (a) Tài khoản đang bật must_change_password ===
        String adminSocketToken = socketCall(dispatcher, "127.0.0.1", "LOGIN", "",
                Map.of("username", "demo_admin", "password", "Demo@12345")).payload().path("token").asText();
        Response adminReset = socketCall(dispatcher, "127.0.0.1", "AUTH_ADMIN_RESET_PASSWORD",
                adminSocketToken, Map.of("accountId", 7L)); // demo07
        assertThat(adminReset.success()).isTrue();
        String tempPwd = adminReset.payload().path("temporaryPassword").asText();
        assertThat(authStore.getState(7L).mustChangePassword()).isTrue();

        // Socket CHẶN: vào phiên hạn chế, DOSSIERS trả FORBIDDEN
        Response sockLogin = socketCall(dispatcher, "10.0.0.7", "LOGIN", "",
                Map.of("username", "demo07", "password", tempPwd));
        assertThat(sockLogin.payload().path("mustChangePassword").asBoolean()).isTrue();
        assertThat(sockLogin.payload().path("restrictedSession").asBoolean()).isTrue();
        assertThat(socketCall(dispatcher, "10.0.0.7", "DOSSIERS",
                sockLogin.payload().path("token").asText(), null).errorCode())
                .isEqualTo(ErrorCode.FORBIDDEN.name());

        // REST BỊ VÒNG QUA: POST /api/auth/login trả HTTP 200 với token đầy đủ và gọi GET /api/auth/me HTTP 200
        var restLoginMustChange = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("username", "demo07", "password", tempPwd))))
                .andReturn().getResponse();
        assertThat(restLoginMustChange.getStatus()).isEqualTo(200);
        String restToken = JSON.readTree(restLoginMustChange.getContentAsString()).path("token").asText();
        assertThat(restToken).isNotBlank();

        var restMeMustChange = mvc.perform(get("/api/auth/me")
                .header("Authorization", "Bearer " + restToken))
                .andReturn().getResponse();
        assertThat(restMeMustChange.getStatus()).isEqualTo(200);
        assertThat(restCore.dossiers(restToken)).isNotNull(); // Không bị chặn nghiệp vụ dù must_change_password=true

        // REST không có endpoint /api/auth/change-password hay /api/auth/forgot-password (trả HTTP 404)
        int changePwdStatus = mvc.perform(post("/api/auth/change-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"x\",\"newPassword\":\"y\"}"))
                .andReturn().getResponse().getStatus();
        int forgotPwdStatus = mvc.perform(post("/api/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"demo07\",\"email\":\"demo07@example.invalid\"}"))
                .andReturn().getResponse().getStatus();
        assertThat(changePwdStatus).as("REST has no /api/auth/change-password mapping").isIn(404, 500);
        assertThat(forgotPwdStatus).as("REST has no /api/auth/forgot-password mapping").isIn(404, 500);

        // === (b) Mật khẩu yếu / Demo@12345 / >72 byte UTF-8 qua REST ===
        var restAdminLogin = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("username", "demo_admin", "password", "Demo@12345"))))
                .andReturn().getResponse();
        assertThat(restAdminLogin.getStatus()).isEqualTo(200);
        String restAdminToken = JSON.readTree(restAdminLogin.getContentAsString()).path("token").asText();

        String over72Utf8 = "ệồữặểờựặểờựặểờựặểờựặểờựặểờựặểờ"; // >72 byte UTF-8
        assertThat(over72Utf8.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(72);

        // Các mẫu mật khẩu yếu bị Socket (PasswordPolicy) từ chối nhưng REST (Passwords.validate cũ) CHẤP NHẬN (HTTP 200)
        Map<String, String> bypassedWeakCases = new java.util.LinkedHashMap<>();
        bypassedWeakCases.put("rest_gap_demo", "Demo@12345");
        bypassedWeakCases.put("rest_gap_common", "password123");
        bypassedWeakCases.put("rest_gap_repeat", "aaaaaaaaaa");
        bypassedWeakCases.put("rest_gap_seq", "1234567890");
        bypassedWeakCases.put("rest_gap_user", "rest_gap_user"); // trùng tên đăng nhập
        bypassedWeakCases.put("rest_gap_len9", "short9999");     // 9 ký tự (<10)

        for (var entry : bypassedWeakCases.entrySet()) {
            // Socket TỪ CHỐI mọi mẫu yếu này
            Response sockCreate = socketCall(dispatcher, "127.0.0.1", "ACCOUNT_CREATE", adminSocketToken, Map.of(
                    "username", entry.getKey() + "_sock",
                    "password", entry.getValue(),
                    "fullName", "Kiểm thử " + entry.getKey(),
                    "email", entry.getKey() + "@example.invalid",
                    "role", "NHAN_VIEN_DAO_TAO"
            ));
            assertThat(sockCreate.success()).as("Socket must reject %s", entry.getKey()).isFalse();

            // REST (POST /api/hoc-vu/tai-khoan) CHẤP NHẬN (HTTP 200) vì chỉ dùng Passwords.validate cũ (8..72 byte)
            var restCreate = mvc.perform(post("/api/hoc-vu/tai-khoan")
                    .header("Authorization", "Bearer " + restAdminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of(
                            "username", entry.getKey(),
                            "password", entry.getValue(),
                            "fullName", "Kiểm thử " + entry.getKey(),
                            "email", entry.getKey() + "@example.invalid",
                            "role", "NHAN_VIEN_DAO_TAO"
                    ))))
                    .andReturn().getResponse();
            assertThat(restCreate.getStatus()).as("REST accepted weak password case %s", entry.getKey()).isEqualTo(200);
            long createdId = JSON.readTree(restCreate.getContentAsString()).path("id").asLong();
            assertThat(authStore.getState(createdId).mustChangePassword()).isFalse();
        }

        // Chỉ <8 ký tự và >72 byte UTF-8 bị REST từ chối (HTTP 400 bởi Passwords.validate cũ)
        int over72Status = mvc.perform(post("/api/hoc-vu/tai-khoan")
                .header("Authorization", "Bearer " + restAdminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of(
                        "username", "rest_gap_utf8",
                        "password", over72Utf8,
                        "fullName", "UTF8 quá 72 byte",
                        "email", "rest_gap_utf8@example.invalid",
                        "role", "NHAN_VIEN_DAO_TAO"
                ))))
                .andReturn().getResponse().getStatus();
        assertThat(over72Status).isEqualTo(400);

        int shortStatus = mvc.perform(post("/api/hoc-vu/tai-khoan")
                .header("Authorization", "Bearer " + restAdminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of(
                        "username", "rest_gap_short",
                        "password", "abc123",
                        "fullName", "Ngắn quá",
                        "email", "rest_gap_short@example.invalid",
                        "role", "NHAN_VIEN_DAO_TAO"
                ))))
                .andReturn().getResponse().getStatus();
        assertThat(shortStatus).isEqualTo(400);

        // === (c) Tài khoản đang bị khóa lũy tiến ở Socket ===
        String attackerIp = "198.51.100.77";
        for (int i = 0; i < 3; i++) {
            assertThat(socketCall(dispatcher, attackerIp, "LOGIN", "",
                    Map.of("username", "demo08", "password", "WrongPwd!1")).success()).isFalse();
        }
        Response socketLocked = socketCall(dispatcher, attackerIp, "LOGIN", "",
                Map.of("username", "demo08", "password", "Demo@12345"));
        assertThat(socketLocked.errorCode()).isEqualTo(ErrorCode.RATE_LIMITED.name());

        // REST BỊ VÒNG QUA từ CÙNG IP attackerIp vì không dùng chung LoginRateLimiter với Socket 9443
        var restFromLockedIp = mvc.perform(post("/api/auth/login")
                .with(r -> { r.setRemoteAddr(attackerIp); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("username", "demo08", "password", "Demo@12345"))))
                .andReturn().getResponse();
        assertThat(restFromLockedIp.getStatus()).isEqualTo(200);

        // Chính bản thân REST chỉ có khóa cố định 5 phút (HTTP 429 sau 5 lần sai), KHÔNG lũy tiến
        String restBruteIp = "198.51.100.88";
        for (int i = 0; i < 5; i++) {
            int st = mvc.perform(post("/api/auth/login")
                    .with(r -> { r.setRemoteAddr(restBruteIp); return r; })
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of("username", "demo08", "password", "WrongPwd!1"))))
                    .andReturn().getResponse().getStatus();
            assertThat(st).isEqualTo(401);
        }
        int restLockedStatus = mvc.perform(post("/api/auth/login")
                .with(r -> { r.setRemoteAddr(restBruteIp); return r; })
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("username", "demo08", "password", "Demo@12345"))))
                .andReturn().getResponse().getStatus();
        assertThat(restLockedStatus).isEqualTo(429);
        // Sau 5 phút 1 giây, tái phạm lần 2 trên REST vẫn khóa đúng 5 phút cố định (không tăng lên 10 phút)
        nowRef.set(nowRef.get().plusSeconds(301));
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login")
                    .with(r -> { r.setRemoteAddr(restBruteIp); return r; })
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(Map.of("username", "demo08", "password", "WrongPwd!1"))));
        }
        Instant lock2 = restLimiter.lockedUntil(restBruteIp, "demo08");
        assertThat(lock2).isNotNull();
        long lock2Seconds = lock2.getEpochSecond() - nowRef.get().getEpochSecond();
        assertThat(lock2Seconds).isEqualTo(300L);

        System.out.printf("REST GAP MEASUREMENTS: (a) must_change_password->REST_LOGIN=%d REST_ME=%d REST_CHANGE_PWD=%d REST_FORGOT=%d | "
                        + "(b) weak_pwds_REST_200=%d/6 over72_REST=%d short_pwd_REST=%d | "
                        + "(c) socket_locked_IP->REST_LOGIN=%d REST_self_lock=%d REST_lock2_fixed_sec=%d%n",
                restLoginMustChange.getStatus(), restMeMustChange.getStatus(), changePwdStatus, forgotPwdStatus,
                bypassedWeakCases.size(), over72Status, shortStatus, restFromLockedIp.getStatus(), restLockedStatus, lock2Seconds);
    }
}
