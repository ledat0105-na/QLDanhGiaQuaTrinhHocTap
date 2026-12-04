package vn.quanlythuctap.server;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;

/** Single standalone entry point for the central TCP Socket Server (no HTTP, REST, or RMI). */
public final class SocketServerMain {
    private SocketServerMain() {}

    public static void main(String[] args) throws Exception {
        ServerConfig config = ServerConfig.load(args);
        ServerRuntime runtime = new ServerRuntime(config);
        UnifiedSocketServer server = new UnifiedSocketServer(config, runtime.dispatcher);
        CountDownLatch shutdown = new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { server.close(); } catch (IOException ignored) {}
            shutdown.countDown();
        }, "qltt-shutdown"));

        System.out.printf("QLThucTap TCP Socket Server sẵn sàng tại %s:%d · mode=%s · routes=%d%n",
                config.host(), server.port(), config.mode(), runtime.dispatcher.routeCount());
        System.out.println("Phân hệ hợp nhất: Auth, Quản lý thực tập, Quy trình & Bàn giao, Minh chứng (Upload/Download), "
                + "Văn bản VB-01..03, Nhập điểm HAI-01..03, Học vụ, Lớp học phần, Điểm học phần, Duyệt & Công bố TRA-01..03, Theo dõi TD-01..03.");
        if ("demo".equals(config.mode())) {
            System.out.println("Chế độ demo (bộ nhớ): mật khẩu chung Demo@12345 (sv01, demo01, demo_gv, demo_pdt, demo_ctsv, demo_giaovu, demo_truongkhoa, demo_admin).");
        }
        shutdown.await();
    }
}
