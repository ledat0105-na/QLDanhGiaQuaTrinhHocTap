package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.JdbcSessionStore;
import vn.quanlythuctap.server.model.MysqlAcademicCatalogStore;
import vn.quanlythuctap.server.model.MysqlClassRosterStore;
import vn.quanlythuctap.server.model.MysqlCourseClassStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

/** Runs the exact same StoreContractTestBase against real MySQL 8.0.40 via Testcontainers + Flyway. */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class MysqlStoreContractTest extends StoreContractTestBase {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("qltt_contract")
            .withUsername("qltt_user")
            .withPassword("qltt_pass");

    private static MysqlStore mysqlStore;
    private static TrackingStore trackingDao;
    private static WorkflowEvidence workflowEvidence;
    private static RequestDispatcher requestDispatcher;

    @BeforeAll
    static void setUpMysql() {
        String url = MYSQL.getJdbcUrl();
        String user = MYSQL.getUsername();
        String pass = MYSQL.getPassword();
        Flyway.configure()
                .dataSource(url, user, pass)
                .locations("classpath:db/migration", "classpath:db/demo")
                .load()
                .migrate();
        // Reset dossier #5 result/evaluations so trackingFullLifecycleContract runs full 3-tier approval from clean state
        try (var c = java.sql.DriverManager.getConnection(url, user, pass); var st = c.createStatement()) {
            st.execute("DELETE FROM ket_qua_thuc_tap WHERE id_ho_so = 5");
            st.execute("DELETE FROM diem_theo_tieu_chi WHERE id_phieu IN (SELECT id_phieu FROM phieu_danh_gia WHERE id_ho_so = 5)");
            st.execute("DELETE FROM phieu_danh_gia WHERE id_ho_so = 5");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        mysqlStore = new MysqlStore(url, user, pass);
        var catalog = new MysqlAcademicCatalogStore(url, user, pass);
        var classes = new MysqlCourseClassStore(url, user, pass);
        var roster = new MysqlClassRosterStore(url, user, pass);
        trackingDao = TrackingConfig.create("mysql", mysqlStore, url, user, pass);
        var process = new WorkflowProcessService(mysqlStore, mysqlStore.documents(), trackingDao);
        var extensions = new WorkflowExtensions(mysqlStore, process);
        workflowEvidence = new WorkflowEvidence(mysqlStore, process);
        var grades = new GradeService(mysqlStore, new GradeRepository(new ObjectMapper(), url, user, pass));
        var docs = new DocumentService(mysqlStore, mysqlStore.documents());
        SocketEventListener errPrinter = new SocketEventListener() {
            @Override public void onServerError(String clientId, String requestId, String user, String module, String errorCode, String message, Throwable cause) {
                System.err.println("[MYSQL-CONTRACT-ERR] " + module + " " + errorCode + ": " + message + " -> " + cause);
                if (cause != null) cause.printStackTrace(System.err);
            }
        };
        requestDispatcher = new RequestDispatcher(
                new InternshipController(mysqlStore, new JdbcSessionStore(url, user, pass), new LoginRateLimiter(50, 60_000, 60_000)),
                docs, grades, new ClientSessionManager(), errPrinter, new LoginRateLimiter(50, 60_000, 60_000))
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(mysqlStore, process, extensions, workflowEvidence, trackingDao);
    }

    @Override protected WorkflowStore store() { return mysqlStore; }
    @Override protected TrackingStore tracking() { return trackingDao; }
    @Override protected WorkflowEvidence evidence() { return workflowEvidence; }
    @Override protected RequestDispatcher dispatcher() { return requestDispatcher; }
}
