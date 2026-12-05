package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.MysqlAcademicCatalogStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.ui.ServerControlCenterFrame;

import javax.net.ServerSocketFactory;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;

/**
 * Unified TCP/TLS Socket Server entry point for VPS (headless) and Desktop (with Server Control Center).
 */
public final class UnifiedServerMain {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : env("SERVER_HOST", "0.0.0.0");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("SERVER_PORT", "9443"));
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Cổng Server phải từ 1 đến 65535.");
        }

        String mode = env("INTERNSHIP_MODE", "demo");
        boolean tlsEnabled = Boolean.parseBoolean(env("TLS_ENABLED", "false"));
        boolean headless = Boolean.parseBoolean(env("SERVER_HEADLESS", "false")) || GraphicsEnvironment.isHeadless();

        MonitoringEngine monitoring = new MonitoringEngine(Path.of(env("MONITORING_LOG", "logs/monitoring-events.log")));
        DbMonitor.bindEngine(monitoring);

        String dbUrl = null;
        String dbUser = null;
        String dbPass = null;
        WorkflowStore store;
        switch (mode) {
            case "demo" -> {
                DemoStore demo = new DemoStore(new DemoAcademicCatalogStore());
                for (long student : new long[]{1, 3}) {
                    DemoWorkflowScenario.practicing(demo, student, 11);
                }
                store = demo;
            }
            case "mysql" -> {
                dbUrl = env("DB_URL", "jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap");
                dbUser = env("DB_USER", "thuctap_app");
                dbPass = env("DB_PASSWORD", "");
                store = new MysqlStore(dbUrl, dbUser, dbPass);
            }
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        }

        ServerSocketFactory ssf = ServerSocketFactory.getDefault();
        if (tlsEnabled) {
            String ksPath = env("TLS_KEYSTORE", "");
            String ksPass = env("TLS_KEYSTORE_PASSWORD", "");
            String ksType = env("TLS_KEYSTORE_TYPE", "PKCS12");
            if (ksPath.isBlank()) {
                throw new IllegalArgumentException("TLS_ENABLED=true nhưng chưa cấu hình TLS_KEYSTORE.");
            }
            ssf = TlsContextFactory.createServerSocketFactory(Path.of(ksPath), ksPass.toCharArray(), ksType);
        }

        InternshipController coreController = new InternshipController(store);
        DocumentService documentService = new DocumentService(store, store.documents());
        GradeService gradeService = new GradeService(store, new GradeRepository(new ObjectMapper(), dbUrl, dbUser, dbPass));

        ClientSessionManager sessionManager = new ClientSessionManager();
        RequestDispatcher dispatcher = new RequestDispatcher(
                coreController, documentService, gradeService, sessionManager, monitoring, new LoginRateLimiter()
        );

        UnifiedSocketServer server = new UnifiedSocketServer(
                host, port, 200, 60_000, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES,
                ssf, sessionManager, dispatcher, monitoring
        );

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.close(); } catch (Exception ignored) {}
            monitoring.close();
        }));

        String endpoint = host + ":" + server.port();
        System.out.printf("Unified Socket Gateway sẵn sàng tại %s · tls=%s · mode=%s · headless=%s%n",
                endpoint, tlsEnabled, mode, headless);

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
}
