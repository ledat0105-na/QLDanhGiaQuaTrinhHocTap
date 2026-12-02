package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.CountDownLatch;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;

/** Standalone HAI TCP server, without starting HTTP or RMI. */
public final class GradeServerMain {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : env("HAI_SOCKET_HOST", "127.0.0.1");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("HAI_SOCKET_PORT", "9091"));
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Cổng phải từ 1 đến 65535.");
        String mode = env("INTERNSHIP_MODE", "demo"), url = null, user = null, password = null;
        WorkflowStore store;
        switch (mode) {
            case "demo" -> {
                DemoStore demo = new DemoStore();
                for (long student : new long[]{1, 3}) {
                    demo.submit(student, 1, 1, "Thực tập phần mềm", "Dữ liệu mẫu nhập điểm");
                    long dossier = demo.listWorkflowDossiers(student).get(0).id();
                    demo.assignAdvisor(12, dossier, 11); demo.decide(14, dossier, true, "");
                    demo.receiveDossier(12, dossier);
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
        GradeService service = new GradeService(store, new GradeRepository(new ObjectMapper(), url, user, password));
        GradeSocketServer server = new GradeSocketServer(host, port, new InternshipController(store), service);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { try { server.close(); } catch (java.io.IOException ignored) {} }));
        System.out.println("HAI Java Socket: " + host + ":" + server.port() + " · mode=" + mode);
        if (mode.equals("demo")) System.out.println("Đăng nhập demo_gv / Demo@12345. Hai SV đã tiếp nhận. Demo mất dữ liệu khi tắt server.");
        new CountDownLatch(1).await();
    }
    private static String env(String name, String fallback) {
        String value = System.getenv(name); return value == null || value.isBlank() ? fallback : value;
    }
}
