package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoClassRosterStore;
import vn.quanlythuctap.server.model.DemoCourseClassStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.MysqlAcademicCatalogStore;
import vn.quanlythuctap.server.model.MysqlClassRosterStore;
import vn.quanlythuctap.server.model.MysqlCourseClassStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;
import vn.quanlythuctap.server.ui.ServerControlCenterFrame;

import javax.net.ServerSocketFactory;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

/**
 * Unified TCP/TLS Socket Server entry point for VPS (headless) and Desktop (with Server Control Center).
 */
public final class UnifiedServerMain {
    public enum AppEnv {
        DEVELOPMENT,
        TEST,
        PRODUCTION;

        public static AppEnv parse(String raw) {
            if (raw == null || raw.isBlank()) return DEVELOPMENT;
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "PROD", "PRODUCTION" -> PRODUCTION;
                case "TEST", "STAGING" -> TEST;
                case "DEV", "DEVELOPMENT" -> DEVELOPMENT;
                default -> throw new IllegalArgumentException("APP_ENV không hợp lệ (chỉ nhận DEVELOPMENT, TEST, PRODUCTION): " + raw);
            };
        }
    }

    public static ServerSocketFactory resolveServerSocketFactory(
            AppEnv appEnv,
            boolean tlsEnabled,
            String keystorePath,
            char[] keystorePassword,
            String keystoreType
    ) throws Exception {
        if (appEnv == AppEnv.PRODUCTION && !tlsEnabled) {
            throw new IllegalStateException(
                    "Môi trường PRODUCTION bắt buộc TLS_ENABLED=true. Từ chối khởi động plaintext TCP.");
        }
        if (!tlsEnabled) {
            return ServerSocketFactory.getDefault();
        }
        if (keystorePath == null || keystorePath.isBlank()) {
            throw new IllegalArgumentException("TLS_ENABLED=true nhưng chưa cấu hình TLS_KEYSTORE.");
        }
        return TlsContextFactory.createServerSocketFactory(
                Path.of(keystorePath.trim()),
                keystorePassword == null ? new char[0] : keystorePassword,
                keystoreType
        );
    }

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : env("SERVER_HOST", "0.0.0.0");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("SERVER_PORT", "9443"));
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Cổng Server phải từ 1 đến 65535.");
        }

        AppEnv appEnv = AppEnv.parse(firstNonBlank(System.getProperty("app.env"), System.getenv("APP_ENV"), "DEVELOPMENT"));
        String mode = env("INTERNSHIP_MODE", "demo");
        String tlsDefault = appEnv == AppEnv.PRODUCTION ? "true" : "false";
        boolean tlsEnabled = Boolean.parseBoolean(firstNonBlank(System.getProperty("tls.enabled"), System.getenv("TLS_ENABLED"), tlsDefault));
        boolean headless = Boolean.parseBoolean(env("SERVER_HEADLESS", "false")) || GraphicsEnvironment.isHeadless();

        String ksPath = firstNonBlank(System.getProperty("tls.keystore"), System.getenv("TLS_KEYSTORE"), "");
        String ksPass = firstNonBlank(System.getProperty("tls.keystore.password"), System.getenv("TLS_KEYSTORE_PASSWORD"), "");
        String ksType = firstNonBlank(System.getProperty("tls.keystore.type"), System.getenv("TLS_KEYSTORE_TYPE"), "PKCS12");
        ServerSocketFactory ssf = resolveServerSocketFactory(appEnv, tlsEnabled, ksPath, ksPass.toCharArray(), ksType);

        MonitoringEngine monitoring = new MonitoringEngine(Path.of(env("MONITORING_LOG", "logs/monitoring-events.log")));
        DbMonitor.bindEngine(monitoring);

        String dbUrl = null;
        String dbUser = null;
        String dbPass = null;
        WorkflowStore store;
        AcademicCatalogStore catalogStore;
        CourseClassStore courseClassStore;
        ClassRosterStore classRosterStore;
        switch (mode) {
            case "demo" -> {
                DemoAcademicCatalogStore demoCatalog = new DemoAcademicCatalogStore();
                DemoStore demo = new DemoStore(demoCatalog);
                for (long student : new long[]{1, 3}) {
                    DemoWorkflowScenario.practicing(demo, student, 11);
                }
                DemoCourseClassStore demoClasses = new DemoCourseClassStore(demoCatalog, demo);
                catalogStore = demoCatalog;
                courseClassStore = demoClasses;
                classRosterStore = new DemoClassRosterStore(demoClasses, demo);
                store = demo;
            }
            case "mysql" -> {
                dbUrl = env("DB_URL", "jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap");
                dbUser = env("DB_USER", "thuctap_app");
                dbPass = env("DB_PASSWORD", "");
                if (Boolean.parseBoolean(env("FLYWAY_ENABLED", "true"))) {
                    boolean baselineOnMigrate = Boolean.parseBoolean(env("FLYWAY_BASELINE_ON_MIGRATE", "false"));
                    String baselineVersion = env("FLYWAY_BASELINE_VERSION", "8");
                    boolean demoSeed = Boolean.parseBoolean(env("FLYWAY_DEMO_SEED", "false"));
                    if (demoSeed && appEnv == AppEnv.PRODUCTION) {
                        throw new IllegalStateException("Không được bật FLYWAY_DEMO_SEED=true trong môi trường PRODUCTION.");
                    }
                    String[] locations = demoSeed
                            ? new String[]{"classpath:db/migration", "classpath:db/demo"}
                            : new String[]{"classpath:db/migration"};
                    org.flywaydb.core.Flyway.configure()
                            .dataSource(dbUrl, dbUser, dbPass)
                            .locations(locations)
                            .baselineOnMigrate(baselineOnMigrate)
                            .baselineVersion(baselineVersion)
                            .load()
                            .migrate();
                }
                catalogStore = new MysqlAcademicCatalogStore(dbUrl, dbUser, dbPass);
                courseClassStore = new MysqlCourseClassStore(dbUrl, dbUser, dbPass);
                classRosterStore = new MysqlClassRosterStore(dbUrl, dbUser, dbPass);
                store = new MysqlStore(dbUrl, dbUser, dbPass);
            }
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        }

        vn.quanlythuctap.server.model.ProductionSafetyGuard.validate(
                appEnv.name(), mode, tlsEnabled, dbUrl, store, false,
                vn.quanlythuctap.server.model.ProductionSafetyGuard.RestHttpGuardMode.fromEnvironment());

        vn.quanlythuctap.server.model.AuthHardeningConfig authConfig =
                vn.quanlythuctap.server.model.AuthHardeningConfig.fromEnvironment();
        vn.quanlythuctap.server.model.PasswordPolicy.reloadBlocklistFromEnvironment();
        LoginRateLimiter loginRateLimiter = LoginRateLimiter.fromConfig(authConfig);
        vn.quanlythuctap.server.model.SessionStore sessionStore = "mysql".equals(mode)
                ? new vn.quanlythuctap.server.model.JdbcSessionStore(dbUrl, dbUser, dbPass)
                : new vn.quanlythuctap.server.model.InMemorySessionStore();
        vn.quanlythuctap.server.model.AuthHardeningStore authHardeningStore = "mysql".equals(mode)
                ? new vn.quanlythuctap.server.model.MysqlAuthHardeningStore(dbUrl, dbUser, dbPass)
                : new vn.quanlythuctap.server.model.DemoAuthHardeningStore();
        vn.quanlythuctap.server.model.AuthHardeningService authHardeningService =
                new vn.quanlythuctap.server.model.AuthHardeningService(store, authHardeningStore, sessionStore, authConfig);
        InternshipController coreController = new InternshipController(store, sessionStore, loginRateLimiter);
        DocumentService documentService = new DocumentService(store, store.documents());
        GradeService gradeService = new GradeService(store, new GradeRepository(new ObjectMapper(), dbUrl, dbUser, dbPass));
        TrackingStore trackingStore = TrackingConfig.create(mode, store, dbUrl, dbUser, dbPass);
        WorkflowProcessService workflowProcess = new WorkflowProcessService(store, store.documents(), trackingStore);
        WorkflowExtensions workflowExtensions = new WorkflowExtensions(store, workflowProcess);
        WorkflowEvidence workflowEvidence = new WorkflowEvidence(store, workflowProcess);

        ClientSessionManager sessionManager = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                coreController, documentService, gradeService, sessionManager, monitoring, loginRateLimiter
        ).withAcademicStores(catalogStore, courseClassStore, classRosterStore)
         .withWorkflowServices(store, workflowProcess, workflowExtensions, workflowEvidence, trackingStore)
         .withAuditLogService(new vn.quanlythuctap.server.monitoring.AuditLogService(monitoring, dbUrl, dbUser, dbPass))
         .withSessionStore(sessionStore)
         .withAuthHardening(authHardeningService)
         .withDistributedUsernameGuard(vn.quanlythuctap.server.socket.DistributedUsernameGuard.fromEnvironment())
         .withEmailNotificationService(vn.quanlythuctap.server.notification.AsyncEmailNotificationService.fromEnv());

        UnifiedSocketServer server = new UnifiedSocketServer(
                host, port, 200, 60_000, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES,
                ssf, sessionManager, dispatcher, monitoring
        );

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.close(); } catch (Exception ignored) {}
            monitoring.close();
        }));

        String endpoint = host + ":" + server.port();
        System.out.printf("Unified Socket Gateway sẵn sàng tại %s · env=%s · tls=%s · mode=%s · headless=%s%n",
                endpoint, appEnv, tlsEnabled, mode, headless);

        if (!headless) {
            SwingUtilities.invokeLater(() -> {
                var frame = new ServerControlCenterFrame(endpoint, tlsEnabled, mode, sessionManager, monitoring, true);
                frame.setVisible(true);
            });
        }

        new CountDownLatch(1).await();
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? fallback : value.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }
}
