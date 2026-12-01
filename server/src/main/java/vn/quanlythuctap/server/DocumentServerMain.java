package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.CountDownLatch;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;

/** Standalone Java Socket entry point. Does not start Spring, HTTP or RMI. */
public final class DocumentServerMain {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : env("VB_SOCKET_HOST", "127.0.0.1");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("VB_SOCKET_PORT", "9090"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Cổng Socket phải từ 1 đến 65535.");
        String mode = env("INTERNSHIP_MODE", "demo");
        String url = null, user = null, password = null;
        WorkflowStore store;
        switch (mode) {
            case "demo" -> {
                DemoStore demo = new DemoStore();
                // Two approved dossiers let the VB-only client demonstrate all three features.
                for (long student : new long[]{1, 3}) {
                    demo.submit(student, 1, 0, "Thực tập phần mềm", "Hồ sơ mẫu cho phân hệ văn bản Socket");
                    long dossier = demo.listWorkflowDossiers(student).get(0).id();
                    demo.assignOrganisation(12, dossier, 1); demo.assignAdvisor(12, dossier, 11);
                    demo.decide(14, dossier, true, "");
                }
                store = demo;
            }
            case "mysql" -> {
                url = env("DB_URL", "jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap");
                user = env("DB_USER", "thuctap_app"); password = env("DB_PASSWORD", "");
                store = new MysqlStore(url, user, password);
            }
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        }
        DocumentRepository repository = new DocumentRepository(new ObjectMapper(), url, user, password);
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
