package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.CountDownLatch;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;

/**
 * Standalone Java Socket entry point (legacy port 9090).
 * @deprecated Dùng {@link UnifiedServerMain} trên cổng TLS Socket 9443.
 */
@Deprecated
public final class DocumentServerMain {
    public static void main(String[] args) throws Exception {
        System.err.println("[DEPRECATED] DocumentServerMain (cổng 9090) đã ngừng phát triển mới; hãy dùng UnifiedServerMain (cổng 9443).");
        String host = args.length > 0 ? args[0] : env("VB_SOCKET_HOST", "127.0.0.1");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("VB_SOCKET_PORT", "9090"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Cổng Socket phải từ 1 đến 65535.");
        String mode = env("INTERNSHIP_MODE", "demo");
        String url = null, user = null, password = null;
        WorkflowStore store;
        switch (mode) {
            case "demo" -> {
                DemoStore demo = new DemoStore();
                for(long student:new long[]{1,3})DemoWorkflowScenario.approve(demo,student,11);
                store = demo;
            }
            case "mysql" -> {
                url = env("DB_URL", "jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap");
                user = env("DB_USER", "thuctap_app"); password = env("DB_PASSWORD", "");
                store = new MysqlStore(url, user, password);
            }
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        }
        DocumentRepository repository = store.documents();
        DocumentSocketServer server = new DocumentSocketServer(host, port, new InternshipController(store), new DocumentService(store, repository));
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { try { server.close(); } catch (java.io.IOException ignored) {} }));
        System.out.println("VB Java Socket sẵn sàng tại " + host + ":" + server.port() + " · mode=" + mode);
        if (mode.equals("demo")) System.out.println("Demo: demo01/demo03, demo_gv, demo_ctsv, demo_admin · mật khẩu Demo@12345. Dữ liệu demo mất khi tắt server.");
        new CountDownLatch(1).await();
    }
    private static String env(String name, String fallback) {
        String value = System.getenv(name); return value == null || value.isBlank() ? fallback : value;
    }
}
