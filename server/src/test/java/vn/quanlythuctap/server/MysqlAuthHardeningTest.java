package vn.quanlythuctap.server;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.server.model.AuthHardeningConfig;
import vn.quanlythuctap.server.model.AuthHardeningStore;
import vn.quanlythuctap.server.model.JdbcSessionStore;
import vn.quanlythuctap.server.model.MysqlAuthHardeningStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.SessionStore;
import vn.quanlythuctap.server.model.WorkflowStore;

import java.sql.DriverManager;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Chạy toàn bộ AuthHardeningTestBase trên MySQL 8.0.40 thật (Testcontainers + Flyway V1–V10 + V100). */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class MysqlAuthHardeningTest extends AuthHardeningTestBase {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("qltt_auth_hardening")
            .withUsername("qltt_user")
            .withPassword("qltt_pass");

    private static String dbUrl;
    private static String dbUser;
    private static String dbPass;
    private static MysqlStore mysqlStore;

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
        mysqlStore = new MysqlStore(dbUrl, dbUser, dbPass);
    }

    @Override
    protected WorkflowStore workflowStore() {
        return mysqlStore;
    }

    @Override
    protected AuthHardeningStore createAuthStore() {
        return new MysqlAuthHardeningStore(dbUrl, dbUser, dbPass);
    }

    @Override
    protected SessionStore createSessionStore(Clock clock) {
        return new JdbcSessionStore(dbUrl, dbUser, dbPass, clock);
    }

    @Test
    void v10MigrationPersistsMustChangePasswordHistoryAndLoginMetadataInMysql() throws Exception {
        AuthHardeningConfig cfg = new AuthHardeningConfig(
                true, true, 5, 0, false, 5, 300, 60, 1, 60, 5, 300, 300, false);
        try (Harness h = createHarness(cfg)) {
            String adminToken = login(h.dispatcher(), "127.0.0.1", "demo_admin", "Demo@12345")
                    .payload().path("token").asText();
            String u = "ah_sql_" + UUID.randomUUID().toString().substring(0, 6);
            String p0 = "hoang-hon-do-tren-song-sai-gon";
            String p1 = "binh-minh-len-tren-dinh-nui-cao";
            long accountId = createUser(h.dispatcher(), adminToken, u, p0, "NHAN_VIEN_DAO_TAO");

            try (var c = DriverManager.getConnection(dbUrl, dbUser, dbPass);
                 var ps = c.prepareStatement("SELECT must_change_password FROM tai_khoan WHERE id_tai_khoan = ?")) {
                ps.setLong(1, accountId);
                try (var rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBoolean(1)).isTrue();
                }
            }

            String token = login(h.dispatcher(), "172.16.0.9", u, p0).payload().path("token").asText();
            assertThat(call(h.dispatcher(), "172.16.0.9", "AUTH_CHANGE_PASSWORD", token,
                    Map.of("currentPassword", p0, "newPassword", p1)).success()).isTrue();

            try (var c = DriverManager.getConnection(dbUrl, dbUser, dbPass)) {
                try (var ps = c.prepareStatement(
                        "SELECT must_change_password, password_changed_at, last_login_at, last_login_ip, failed_since_last_login "
                                + "FROM tai_khoan WHERE id_tai_khoan = ?")) {
                    ps.setLong(1, accountId);
                    try (var rs = ps.executeQuery()) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getBoolean(1)).isFalse();
                        assertThat(rs.getTimestamp(2)).isNotNull();
                        assertThat(rs.getTimestamp(3)).isNotNull();
                        assertThat(rs.getString(4)).isEqualTo("172.16.0.9");
                        assertThat(rs.getInt(5)).isZero();
                    }
                }
                try (var ps = c.prepareStatement("SELECT COUNT(*) FROM lich_su_mat_khau WHERE id_tai_khoan = ?")) {
                    ps.setLong(1, accountId);
                    try (var rs = ps.executeQuery()) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getInt(1)).isEqualTo(1);
                    }
                }
            }
        }
    }
}
