package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.Window;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketRequest;
import vn.quanlythuctap.api.SocketResponse;

/** Exercises the role-specific Swing workflow screen against a pure TCP Socket fixture (zero HTTP). */
public final class WorkflowWindowSmoke {
    private record Role(String name, String stage, int dossierActions, int preliminaryActions, int planActions) {}
    private static final List<Role> ROLES = List.of(
            new Role("NHAN_VIEN_DAO_TAO", "CHO_XAC_MINH", 1, 3, 0),
            new Role("PHO_PHONG_DAO_TAO", "CHO_XAC_MINH", 1, 3, 0),
            new Role("NHAN_VIEN_CTSV", "CHO_XAC_MINH", 1, 2, 0),
            new Role("PHO_PHONG_CTSV", "CHO_XAC_MINH", 1, 2, 0),
            new Role("GIAO_VU", "GIAO_VU_VONG_1", 2, 0, 5),
            new Role("PHO_KHOA", "CHO_PHO_KHOA", 1, 0, 1),
            new Role("TRUONG_KHOA", "CHO_TRUONG_KHOA", 2, 0, 1),
            new Role("BAN_GIAM_HIEU", "DANG_THUC_TAP", 1, 0, 2),
            new Role("HANH_CHINH", "DANG_THUC_TAP", 0, 0, 0),
            new Role("SINH_VIEN", "DANG_THUC_TAP", 2, 0, 0),
            new Role("DON_VI_THUC_TAP", "CHO_DON_VI_XAC_NHAN", 2, 0, 0),
            new Role("NGUOI_QUAN_LY_THUC_TAP", "DANG_THUC_TAP", 2, 0, 0),
            new Role("NGUOI_HUONG_DAN", "DANG_THUC_TAP", 1, 0, 0),
            new Role("GIANG_VIEN_HUONG_DAN", "DANG_THUC_TAP", 1, 0, 0),
            new Role("QUAN_TRI", "DANG_THUC_TAP", 0, 0, 0));

    public static void main(String[] args) throws Exception {
        var counts = new ConcurrentHashMap<String, AtomicInteger>();
        ExecutorService pool = Executors.newCachedThreadPool();
        try (ServerSocket listener = new ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))) {
            int port = listener.getLocalPort();
            pool.submit(() -> {
                while (!listener.isClosed()) {
                    try {
                        Socket client = listener.accept();
                        pool.submit(() -> handleFixture(client, counts));
                    } catch (IOException ignored) {
                        break;
                    }
                }
            });

            for (var role : ROLES) {
                var actor = new Session(role.name(), 1, role.name(), role.name(),
                        role.name().equals("SINH_VIEN"), role.name().equals("TRUONG_KHOA"));
                JFrame window = edt(() -> {
                    var w = new WorkflowWindow(actor, "127.0.0.1", port);
                    w.setVisible(true);
                    return w;
                });
                await(() -> edt(() -> rows(window) == 1), "Tải hồ sơ " + role.name());
                check(edt(() -> actions(window) == role.dossierActions()), "Sai thao tác hồ sơ cho " + role.name());
                switchMode(window, 1, role, "so-bo", role.preliminaryActions(), counts);
                switchMode(window, 2, role, "dot", role.planActions(), counts);
                edt(() -> { window.dispose(); return null; });
            }
            edt(() -> { for (Window w : Window.getWindows()) w.dispose(); return null; });
            System.out.println("Workflow Swing UI smoke OK (TCP Socket): " + ROLES.size() + " roles, three work queues per role.");
        } finally {
            pool.shutdownNow();
        }
    }

    private static void handleFixture(Socket socket, Map<String, AtomicInteger> counts) {
        try (socket) {
            socket.setSoTimeout(5000);
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            while (true) {
                SocketRequest.Frame frame;
                try { frame = SocketProtocol.readRequest(in); }
                catch (EOFException e) { break; }
                SocketRequest req = frame.request();
                String role = req.token();
                String resource = req.params().getOrDefault("resource", "");
                String json;
                if (resource.equals("/api/quy-trinh/ho-so")) {
                    json = "[{\"dossier\":{\"id\":1,\"studentCode\":\"SV001\",\"studentName\":\"Sinh viên kiểm thử\",\"status\":\"CHO_DUYET\"},\"process\":{\"values\":{\"stage\":\"" + stage(role) + "\"},\"transfers\":[]}}]";
                    counts.computeIfAbsent(role + "/ho-so", k -> new AtomicInteger()).incrementAndGet();
                } else if (resource.equals("/api/quy-trinh/so-bo")) {
                    json = "[{\"student\":{\"studentId\":1,\"studentCode\":\"SV001\",\"fullName\":\"Sinh viên kiểm thử\"},\"process\":{\"values\":{\"stage\":\"" + stage(role) + "\"},\"transfers\":[]}}]";
                    counts.computeIfAbsent(role + "/so-bo", k -> new AtomicInteger()).incrementAndGet();
                } else {
                    json = "[{\"id\":1,\"name\":\"Đợt kiểm thử\",\"status\":\"NHAP\",\"process\":{\"values\":{\"stage\":\"" + stage(role) + "\"},\"transfers\":[]}}]";
                    counts.computeIfAbsent(role + "/dot", k -> new AtomicInteger()).incrementAndGet();
                }
                JsonNode data = SocketProtocol.JSON.readTree(json);
                SocketProtocol.writeResponse(out, SocketResponse.ok(req.requestId(), "OK", data), null);
            }
        } catch (IOException ignored) {}
    }

    private static void switchMode(JFrame window, int mode, Role role, String endpoint, int expected, Map<String, AtomicInteger> counts) throws Exception {
        String key = role.name() + "/" + endpoint;
        int before = counts.computeIfAbsent(key, k -> new AtomicInteger()).get();
        edt(() -> { field(window, "mode", JComboBox.class).setSelectedIndex(mode); return null; });
        await(() -> counts.get(key).get() > before && edt(() -> rows(window) == 1 && actions(window) == expected), "Tải " + endpoint + " cho " + role.name());
    }

    private static String stage(String role) { return ROLES.stream().filter(r -> r.name().equals(role)).findFirst().orElseThrow().stage(); }
    private static int rows(JFrame w) throws Exception { return ((List<?>) field(w, "rows", List.class)).size(); }
    private static int actions(JFrame w) throws Exception { return ((JComboBox<?>) field(w, "actions", JComboBox.class)).getItemCount(); }
    private static <T> T field(Object target, String name, Class<T> type) throws Exception { Field f = target.getClass().getDeclaredField(name); f.setAccessible(true); return type.cast(f.get(target)); }
    private static <T> T edt(Callable<T> action) throws Exception { var task = new FutureTask<>(action); SwingUtilities.invokeAndWait(task); return task.get(); }
    private static void await(Callable<Boolean> condition, String label) throws Exception { long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12); while (System.nanoTime() < end) { if (condition.call()) return; Thread.sleep(50); } throw new AssertionError("Timeout: " + label); }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
