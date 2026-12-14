package vn.quanlythuctap.server;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.MysqlAcademicCatalogStore;
import vn.quanlythuctap.server.model.MysqlClassRosterStore;
import vn.quanlythuctap.server.model.MysqlCourseClassStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.OtpPasswordResetService;
import vn.quanlythuctap.server.model.WorkflowStore.AccountDraft;

import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real MySQL 8 integration tests via Testcontainers + Flyway.
 * Never touches host port 3306.
 */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class MysqlIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("qltt_test")
            .withUsername("qltt_user")
            .withPassword("qltt_pass");

    @Test
    void productionFlywayMigrationsRunCleanlyWithZeroDemoAccounts() throws Exception {
        String prodDb = "qltt_prod_check";
        try (var conn = DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
             var st = conn.createStatement()) {
            st.execute("CREATE DATABASE IF NOT EXISTS " + prodDb + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            st.execute("GRANT ALL PRIVILEGES ON " + prodDb + ".* TO '" + MYSQL.getUsername() + "'@'%'");
        }

        String prodUrl = MYSQL.getJdbcUrl().replace("/qltt_test", "/" + prodDb);
        var result = Flyway.configure()
                .dataSource(prodUrl, MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
        assertThat(result.migrationsExecuted).isEqualTo(10);

        try (var conn = DriverManager.getConnection(prodUrl, MYSQL.getUsername(), MYSQL.getPassword());
             var st = conn.createStatement();
             var rs = st.executeQuery("SELECT COUNT(*) FROM tai_khoan")) {
            rs.next();
            assertThat(rs.getInt(1)).isZero();
        }
    }

    @Test
    void demoFlywaySeedAndMysqlStoresWorkEndToEndOnRealMysql8() throws Exception {
        var result = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo")
                .load()
                .migrate();
        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(10);

        String url = MYSQL.getJdbcUrl();
        String user = MYSQL.getUsername();
        String pass = MYSQL.getPassword();

        var mysqlStore = new MysqlStore(url, user, pass);
        var controller = new InternshipController(mysqlStore);

        // Login with real MySQL BCrypt password
        var admin = controller.login("demo_admin", "Demo@12345".toCharArray());
        assertThat(admin.role()).isEqualTo("QUAN_TRI");
        var pdt = controller.login("demo_pdt", "Demo@12345".toCharArray());
        assertThat(pdt.role()).isEqualTo("NHAN_VIEN_DAO_TAO");
        var student = controller.login("demo01", "Demo@12345".toCharArray());
        assertThat(student.student()).isTrue();

        // Create account + login on real MySQL
        var created = mysqlStore.createManagedAccount(new AccountDraft(
                "mysql_staff_1", "StaffPass1", "Nhân viên MySQL", "mysql.staff@truong.edu.vn",
                "NHAN_VIEN_DAO_TAO", null, null, "HOAT_DONG"));
        assertThat(created.id()).isPositive();
        var staffSession = controller.login("mysql_staff_1", "StaffPass1".toCharArray());
        assertThat(staffSession.role()).isEqualTo("NHAN_VIEN_DAO_TAO");

        // OTP password reset on real MySQL with fake Clock
        var now = new AtomicReference<>(Instant.parse("2026-12-07T09:00:00Z"));
        Clock fakeClock = new Clock() {
            @Override public ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        var otpService = new OtpPasswordResetService(mysqlStore, fakeClock);
        var otpReq = otpService.requestOtp("mysql_staff_1", "mysql.staff@truong.edu.vn");
        assertThat(otpReq.devOtp()).matches("\\d{6}");

        var verified = otpService.verifyOtp("mysql_staff_1", otpReq.devOtp());
        otpService.resetPassword("mysql_staff_1", verified.resetToken(), "NewMysqlPass2".toCharArray());

        assertThatThrownBy(() -> controller.login("mysql_staff_1", "StaffPass1".toCharArray()))
                .isInstanceOf(BusinessException.class);
        assertThat(controller.login("mysql_staff_1", "NewMysqlPass2".toCharArray()).accountId())
                .isEqualTo(created.id());

        // Academic catalog, course class, and roster stores on real MySQL
        var catalogStore = new MysqlAcademicCatalogStore(url, user, pass);
        assertThat(catalogStore.listFaculties()).isNotEmpty();
        assertThat(catalogStore.listSemesters()).isNotEmpty();
        assertThat(catalogStore.listCourses()).isNotEmpty();

        var classStore = new MysqlCourseClassStore(url, user, pass);
        var classes = classStore.list(null, null, null, null, null, null);
        assertThat(classes).isNotEmpty();

        var rosterStore = new MysqlClassRosterStore(url, user, pass);
        assertThat(rosterStore.list(classes.get(0).id(), true)).isNotEmpty();

        // Parity check: DemoStore and MysqlStore both enforce case-sensitive username
        assertThat(mysqlStore.byUsername("Demo01")).isNull();
        assertThat(mysqlStore.byUsername("demo01")).isNotNull();
        assertThat(new vn.quanlythuctap.server.model.DemoStore().byUsername("Demo01")).isNull();

        // Persistent JdbcSessionStore on real MySQL 8
        var jdbcSessions = new vn.quanlythuctap.server.model.JdbcSessionStore(url, user, pass);
        String persistentToken = jdbcSessions.create(created.id(), java.time.Duration.ofMinutes(30));
        assertThat(persistentToken).hasSize(43);
        assertThat(jdbcSessions.resolveAccountId(persistentToken)).contains(created.id());
        jdbcSessions.revoke(persistentToken);
        assertThat(jdbcSessions.resolveAccountId(persistentToken)).isEmpty();
    }
}
