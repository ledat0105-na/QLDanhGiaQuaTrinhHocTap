package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AuthHardeningConfig;
import vn.quanlythuctap.server.model.AuthHardeningService;
import vn.quanlythuctap.server.model.JdbcSessionStore;
import vn.quanlythuctap.server.model.MysqlAuthHardeningStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.PasswordPolicy;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Kiểm thử Mục 5 + Mục 2a/2b (Phục hồi quản trị cục bộ chỉ chạy trực tiếp trên server/DB)
 * trên MySQL 8.0.40 thật via Testcontainers + Flyway V1–V10 + V100.
 */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class AdminRecoveryTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("qltt_recovery")
            .withUsername("qltt_user")
            .withPassword("qltt_pass");

    private static String dbUrl;
    private static String dbUser;
    private static String dbPass;

    @BeforeAll
    static void setUpMysql() {
        dbUrl = MYSQL.getJdbcUrl();
        dbUser = MYSQL.getUsername();
        dbPass = MYSQL.getPassword();
        Flyway.configure()
                .dataSource(dbUrl, dbUser, dbPass)
                .locations("classpath:db/migration", "classpath:db/demo")
                .load()
                .migrate();
    }

    @Test
    void unlocksLockedAndStuckAdminWritesRestrictedPasswordFileAndAuditLogWithoutLeakingSecret() throws Exception {
        var mysqlStore = new MysqlStore(dbUrl, dbUser, dbPass);
        var sessions = new JdbcSessionStore(dbUrl, dbUser, dbPass);
        var authStore = new MysqlAuthHardeningStore(dbUrl, dbUser, dbPass);
        var cfg = new AuthHardeningConfig(true, true, 5, 30, true, 5, 300, 60, 2, 3600, 5, 300, 300, false);
        var dispatcher = new RequestDispatcher(
                new InternshipController(mysqlStore, sessions, new LoginRateLimiter()),
                null, null, new ClientSessionManager(), SocketEventListener.NOOP, new LoginRateLimiter())
                .withWorkflowServices(mysqlStore, null, null, null, null)
                .withSessionStore(sessions)
                .withAuthHardening(new AuthHardeningService(mysqlStore, authStore, sessions, cfg));

        String adminUser = "admin_stuck_" + UUID.randomUUID().toString().substring(0, 6);
        String adminPass = "bien-xanh-mua-thu-sai-gon-2026";
        var created = mysqlStore.createManagedAccount(new vn.quanlythuctap.server.model.WorkflowStore.AccountDraft(
                adminUser, adminPass, "Quản trị dự phòng", adminUser + "@example.invalid",
                "QUAN_TRI", null, null, "HOAT_DONG"));
        String staleToken = sessions.create(created.id(), java.time.Duration.ofHours(1));

        try (var c = DriverManager.getConnection(dbUrl, dbUser, dbPass);
             var ps = c.prepareStatement(
                     "UPDATE tai_khoan SET trang_thai='BI_KHOA', must_change_password=1, "
                             + "password_changed_at=DATE_SUB(NOW(), INTERVAL 90 DAY), failed_since_last_login=7 "
                             + "WHERE id_tai_khoan=?")) {
            ps.setLong(1, created.id());
            ps.executeUpdate();
        }

        // Trước khi phục hồi: không đăng nhập được
        assertThat(login(dispatcher, adminUser, adminPass).success()).isFalse();

        // 1. Phục hồi mở khóa + gỡ kẹt must_change_password (giữ nguyên mật khẩu)
        Path tempDir = Files.createTempDirectory("admin-rec-");
        Path auditLog = tempDir.resolve("admin-recovery.log");
        var res = AdminRecoveryMain.recoverAdmin(
                dbUrl, dbUser, dbPass, adminUser,
                "Phuc hoi quan tri vien bi khoa va ket ep doi mat khau", false, null, auditLog);

        assertThat(res.previousStatus()).isEqualTo("BI_KHOA");
        assertThat(res.previousMustChangePassword()).isTrue();
        assertThat(res.passwordReset()).isFalse();
        assertThat(res.passwordOutPath()).isNull();
        assertThat(sessions.resolveAccountId(staleToken)).isEmpty();

        Response afterUnlock = login(dispatcher, adminUser, adminPass);
        assertThat(afterUnlock.success()).as("Admin login after recovery: %s", afterUnlock.message()).isTrue();
        assertThat(afterUnlock.payload().path("mustChangePassword").asBoolean()).isFalse();
        assertThat(afterUnlock.payload().path("restrictedSession").asBoolean()).isFalse();

        // 2. Chế độ --reset-password=true ghi mật khẩu tạm vào tệp --password-out (KHÔNG in ra màn hình, KHÔNG ghi log)
        Path passwordOut = tempDir.resolve("once-admin.pwd");
        var resWithReset = AdminRecoveryMain.recoverAdmin(
                dbUrl, dbUser, dbPass, adminUser,
                "Dat lai mat khau khan cap cho tai khoan quan tri", true, passwordOut, auditLog);
        assertThat(resWithReset.passwordReset()).isTrue();
        assertThat(resWithReset.passwordOutPath()).isEqualTo(passwordOut);
        assertThat(Files.exists(passwordOut)).isTrue();
        String emergencyPwd = Files.readString(passwordOut, StandardCharsets.UTF_8).trim();
        assertThat(emergencyPwd).hasSize(16);
        PasswordPolicy.validate(emergencyPwd.toCharArray(), PasswordPolicy.Context.empty());

        Response afterResetLogin = login(dispatcher, adminUser, emergencyPwd);
        assertThat(afterResetLogin.success()).isTrue();
        assertThat(afterResetLogin.payload().path("mustChangePassword").asBoolean()).isFalse();

        // Kiểm tra nhật ký kiểm toán JSON có đủ 2 bản ghi và TUYỆT ĐỐI KHÔNG chứa mật khẩu
        List<String> lines = Files.readAllLines(auditLog, StandardCharsets.UTF_8);
        assertThat(lines).hasSize(2);
        String allLogs = String.join("\n", lines);
        assertThat(allLogs).contains("ADMIN_LOCAL_RECOVERY").contains(adminUser);
        assertThat(allLogs).doesNotContain(emergencyPwd).doesNotContain(adminPass);
        JsonNode firstRec = ProtocolEnvelope.mapper().readTree(lines.get(0));
        assertThat(firstRec.path("newStatus").asText()).isEqualTo("HOAT_DONG");
        assertThat(firstRec.path("newMustChangePassword").asBoolean()).isFalse();
    }

    @Test
    void enforcesEnvOnlyDbCredentialsRejectsNonAdminAndRequiresPasswordOutOnReset() throws Exception {
        // Cấm truyền thông tin DB / mật khẩu qua tham số dòng lệnh
        assertThatThrownBy(() -> AdminRecoveryMain.parseAndValidateArgs(
                new String[]{"--username=demo_admin", "--reason=Phuc hoi", "--db-password=secret"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("biến môi trường");
        assertThatThrownBy(() -> AdminRecoveryMain.parseAndValidateArgs(
                new String[]{"--username=demo_admin", "--reason=Phuc hoi", "--jdbc-url=jdbc:mysql://x/y"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("biến môi trường");
        assertThatThrownBy(() -> AdminRecoveryMain.parseAndValidateArgs(
                new String[]{"--username=demo_admin", "--reason=Phuc hoi", "--db-user=root"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("biến môi trường");
        assertThatThrownBy(() -> AdminRecoveryMain.parseAndValidateArgs(
                new String[]{"--username=demo_admin", "--reason=Phuc hoi", "-psecret"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("biến môi trường");

        // Bắt buộc --password-out khi bật --reset-password=true
        assertThatThrownBy(() -> AdminRecoveryMain.parseAndValidateArgs(
                new String[]{"--username=demo_admin", "--reason=Phuc hoi quan tri", "--reset-password=true"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--password-out");

        // Cấm tác động tài khoản không phải QUAN_TRI và cấm lý do quá ngắn
        Path auditLog = Files.createTempDirectory("admin-rec-err-").resolve("admin-recovery.log");
        assertThatThrownBy(() -> AdminRecoveryMain.recoverAdmin(
                dbUrl, dbUser, dbPass, "demo01", "Thu mo khoa sinh vien", false, null, auditLog))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("QUAN_TRI");
        assertThatThrownBy(() -> AdminRecoveryMain.recoverAdmin(
                dbUrl, dbUser, dbPass, "demo_admin", "abc", false, null, auditLog))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Lý do phục hồi");
    }

    private static Response login(RequestDispatcher d, String user, String pass) {
        var node = ProtocolEnvelope.mapper().valueToTree(Map.of("username", user, "password", pass));
        return d.dispatch("rec-client", "127.0.0.1",
                new Request("rec-" + UUID.randomUUID().toString().substring(0, 8),
                        ProtocolEnvelope.PROTOCOL_VERSION, "LOGIN", "", node));
    }
}
