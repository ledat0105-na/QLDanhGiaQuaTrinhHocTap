package vn.quanlythuctap.server.monitoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.RequestDispatcher;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 2.2 verification: Admin-only paginated AuditLogService on both in-memory MonitoringEngine
 * and real MySQL 8 {@code lich_su_xu_ly}, with strict secret redaction.
 */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class AuditLogServiceTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("ql_thuctap_audit")
            .withUsername("qltt_audit")
            .withPassword("AuditPass@12345");

    @Test
    void inMemoryAuditLogEnforcesAdminRbacPaginationFilteringAndRedaction(@TempDir Path tempDir) throws Exception {
        DemoStore store = new DemoStore();
        ObjectMapper json = new ObjectMapper();
        InternshipController core = new InternshipController(store);
        DocumentService docSvc = new DocumentService(store, store.documents());
        GradeService gradeSvc = new GradeService(store, new GradeRepository(json, null, null, null));
        ClientSessionManager sessions = new ClientSessionManager();

        try (MonitoringEngine monitoring = new MonitoringEngine(tempDir.resolve("audit.log"))) {
            for (int i = 0; i < 5; i++) {
                monitoring.publish(MonitoringEvent.create(
                        MonitoringEvent.EventType.SECURITY_EVENT, MonitoringEvent.Severity.INFO,
                        "req-" + i, "cli-1", "demo01", "Auth", 5, "OK",
                        Map.of("password", "SecretPass" + i, "detail", "token=abc999 Bearer xyzSecret")));
            }
            Thread.sleep(350); // allow async drain

            RequestDispatcher d = new RequestDispatcher(core, docSvc, gradeSvc, sessions, monitoring);
            String adminToken = d.dispatch("c1", "127.0.0.1",
                    Request.of("LOGIN", "", Map.of("username", "demo_admin", "password", "Demo@12345"))).payload().path("token").asText();
            String svToken = d.dispatch("c1", "127.0.0.1",
                    Request.of("LOGIN", "", Map.of("username", "demo01", "password", "Demo@12345"))).payload().path("token").asText();

            // Non-admin rejected
            Response denied = d.dispatch("c1", "127.0.0.1", Request.of("AUDIT_LOG_LIST", svToken, Map.of()));
            assertThat(denied.success()).isFalse();

            // Admin paginated + filtered + redacted
            Response page0 = d.dispatch("c1", "127.0.0.1", Request.of("AUDIT_LOG_LIST", adminToken,
                    Map.of("actor", "demo01", "category", "SECURITY_EVENT", "page", 0, "pageSize", 2)));
            assertThat(page0.success()).isTrue();
            assertThat(page0.payload().path("items").size()).isEqualTo(2);
            assertThat(page0.payload().path("total").asLong()).isGreaterThanOrEqualTo(5);
            String serialized = page0.payload().toString();
            assertThat(serialized).doesNotContain("SecretPass");
            assertThat(serialized).doesNotContain("abc999");
            assertThat(serialized).doesNotContain("xyzSecret");
        }
    }

    @Test
    void mysqlAuditLogQueriesLichSuXuLyWithPaginationAndRedaction() throws Exception {
        Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo")
                .load()
                .migrate();

        try (Connection c = DriverManager.getConnection(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
             Statement s = c.createStatement()) {
            s.execute("""
                    INSERT INTO lich_su_xu_ly (id_ho_so, id_dot, id_nguoi_xu_ly, buoc_xu_ly, hanh_dong,
                      trang_thai_cu, trang_thai_moi, du_lieu_truoc, du_lieu_sau, ly_do, thoi_gian)
                    VALUES (NULL, NULL, 1, 'BAO_MAT', 'DOI_MAT_KHAU', 'CU', 'MOI',
                      JSON_OBJECT('a', 1), JSON_OBJECT('a', 2), 'password=LeakMe123 Bearer TopSecretTok', CURRENT_TIMESTAMP)
                    """);
        }

        AuditLogService svc = new AuditLogService(null, MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Session admin = new Session("t", 15, "Admin", "QUAN_TRI", false, false);
        Session student = new Session("t2", 1, "SV", "SINH_VIEN", true, false);

        assertThatThrownBy(() -> svc.query(student, "", "", "", "", 0, 10)).isInstanceOf(BusinessException.class);

        var page = svc.query(admin, "", "BAO_MAT", "", "", 0, 10);
        assertThat(page.total()).isGreaterThanOrEqualTo(1);
        assertThat(page.items().get(0).detail()).doesNotContain("LeakMe123").doesNotContain("TopSecretTok").contains("***");
    }
}
