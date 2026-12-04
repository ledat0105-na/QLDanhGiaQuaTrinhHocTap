package vn.quanlythuctap.client;

import java.awt.Window;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import vn.quanlythuctap.api.DocumentSocketClient;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.ServerConfig;
import vn.quanlythuctap.server.ServerRuntime;
import vn.quanlythuctap.server.UnifiedSocketServer;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DemoWorkflowScenario;

/** Swing UI integration test for BUG-02 (VB-01..VB-03 RBAC and actions over TCP Socket). */
public final class DocumentClientSmoke {
    private static int assertions;
    @FunctionalInterface private interface Condition { boolean test() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore();
        long dossierId = DemoWorkflowScenario.practicing(store, 1, 11);
        ServerConfig config = ServerConfig.demo(0);
        ServerRuntime runtime = new ServerRuntime(config, store);
        try (UnifiedSocketServer server = new UnifiedSocketServer(config, runtime.dispatcher)) {
            int port = server.port();
            DocumentSocketClient api = new DocumentSocketClient("127.0.0.1", port);

            // 1. GIAO_VU creates & submits GIAY_GIOI_THIEU via TCP Socket, verify Swing UI buttons at each stage
            Session gv = api.login("demo_giaovu", "Demo@12345".toCharArray());
            DocumentClientMain win = open(port, gv);
            awaitLoaded(win);
            check(btn(win, "create").isEnabled(), "GIAO_VU must be allowed to create GIAY_GIOI_THIEU/QUYET_DINH");
            check(!btn(win, "sign").isEnabled() && !btn(win, "checkAdmin").isEnabled() && !btn(win, "stamp").isEnabled(),
                    "GIAO_VU must not see sign/checkAdmin/stamp enabled");

            Version letter = api.create(gv.token(), dossierId,
                    new Draft("GIAY_GIOI_THIEU", "Giấy giới thiệu UI smoke", "", "Nội dung giới thiệu sinh viên.", "", "Đơn vị mẫu", 2, "Danh sách kèm theo"));
            check(letter.content().contains("Số bản: 2") && letter.content().contains("Phụ lục: Danh sách kèm theo"),
                    "AUDIT-01: copies and appendices must be preserved via DOCUMENTS.CREATE");
            reload(win);
            check(btn(win, "submit").isEnabled(), "GIAO_VU must see submit enabled on NHAP GIAY_GIOI_THIEU");
            check(!btn(win, "sign").isEnabled(), "GIAO_VU cannot sign GIAY_GIOI_THIEU");
            api.act(gv.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "SUBMIT", "");
            close(win);

            // 2. CTSV must NOT have VB-03 create/submit/sign/stamp/issue enabled (old BUG-02 check)
            Session ctsv = api.login("demo_ctsv", "Demo@12345".toCharArray());
            win = open(port, ctsv);
            awaitLoaded(win);
            check(!btn(win, "create").isEnabled(), "CTSV must NOT create GIAY_GIOI_THIEU");
            check(!btn(win, "sign").isEnabled(), "CTSV must NOT sign GIAY_GIOI_THIEU");
            check(!btn(win, "checkAdmin").isEnabled() && !btn(win, "stamp").isEnabled() && !btn(win, "issue").isEnabled(),
                    "CTSV must NOT check/stamp/issue GIAY_GIOI_THIEU");
            close(win);

            // 3. TRUONG_KHOA signs CHO_KY GIAY_GIOI_THIEU -> DA_KY
            Session tk = api.login("demo_truongkhoa", "Demo@12345".toCharArray());
            win = open(port, tk);
            awaitLoaded(win);
            check(!btn(win, "create").isEnabled(), "TRUONG_KHOA must not create GIAY_GIOI_THIEU");
            check(btn(win, "sign").isEnabled(), "TRUONG_KHOA must see sign enabled on CHO_KY GIAY_GIOI_THIEU");
            check(!btn(win, "checkAdmin").isEnabled() && !btn(win, "stamp").isEnabled(),
                    "TRUONG_KHOA must not see admin actions enabled");
            api.act(tk.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "SIGN", "");
            reload(win);
            check(!btn(win, "sign").isEnabled(), "TRUONG_KHOA sign disabled once DA_KY");
            close(win);

            // 4. HANH_CHINH: CHECK_ADMIN -> STAMP -> ISSUE -> RECEIVE (and RETURN on QUYET_DINH)
            Session hc = api.login("demo_hanhchinh", "Demo@12345".toCharArray());
            win = open(port, hc);
            awaitLoaded(win);
            check(btn(win, "checkAdmin").isEnabled(), "HANH_CHINH must see checkAdmin enabled on DA_KY");
            check(btn(win, "returnDoc").isEnabled(), "HANH_CHINH must see returnDoc enabled on DA_KY");
            check(!btn(win, "stamp").isEnabled(), "HANH_CHINH stamp must stay disabled BEFORE CHECK_ADMIN");
            api.act(hc.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "CHECK_ADMIN",
                    "THAM_QUYEN,THE_THUC,SO_VAN_BAN,PHU_LUC,DANH_SACH,HIEU_LUC");
            reload(win);
            check(!btn(win, "checkAdmin").isEnabled(), "checkAdmin disabled after CHECK_ADMIN recorded");
            check(btn(win, "stamp").isEnabled(), "HANH_CHINH stamp enabled AFTER CHECK_ADMIN");
            api.act(hc.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "STAMP", "");
            reload(win);
            check(btn(win, "issue").isEnabled(), "HANH_CHINH issue enabled on DA_DONG_DAU");
            api.act(hc.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "ISSUE", "");
            reload(win);
            check(btn(win, "receive").isEnabled(), "HANH_CHINH receive enabled on DA_PHAT_HANH");
            api.act(hc.token(), dossierId, "GIAY_GIOI_THIEU", letter.revision(), "RECEIVE", LocalDate.now().toString());
            reload(win);
            check(!btn(win, "receive").isEnabled(), "HANH_CHINH receive disabled once returnedAt recorded");

            // Test QUYET_DINH + RETURN
            Version decision = api.create(gv.token(), dossierId,
                    new Draft("QUYET_DINH", "Quyết định thực tập", "", "Nội dung quyết định.", "", "Đơn vị mẫu", 1, ""));
            api.act(gv.token(), dossierId, "QUYET_DINH", decision.revision(), "SUBMIT", "");
            reload(win);
            check(btn(win, "returnDoc").isEnabled(), "HANH_CHINH can return CHO_KY QUYET_DINH");
            Version returned = api.act(hc.token(), dossierId, "QUYET_DINH", decision.revision(), "RETURN", "Thiếu số quyết định");
            check("TRA_LAI".equals(returned.status()), "RETURN sets status to TRA_LAI");
            close(win);

            // 5. Standalone login still works on DocumentClientMain(host, port)
            DocumentClientMain standalone = edt(() -> {
                DocumentClientMain w = new DocumentClientMain("127.0.0.1", port);
                w.setVisible(true);
                return w;
            });
            edt(() -> {
                field(standalone, "username", JTextField.class).setText("demo01");
                field(standalone, "password", JPasswordField.class).setText("Demo@12345");
                field(standalone, "login", JButton.class).doClick();
                return null;
            });
            awaitLoaded(standalone);
            check(btn(standalone, "create").isEnabled(), "SINH_VIEN standalone login can create DE_CUONG");
            close(standalone);

            edt(() -> { for (Window w : Window.getWindows()) w.dispose(); return null; });
            System.out.println("DocumentClientMain Swing UI smoke OK (TCP Socket): " + assertions + " assertions passed.");
        }
    }

    private static DocumentClientMain open(int port, Session session) throws Exception {
        return edt(() -> {
            DocumentClientMain w = new DocumentClientMain("127.0.0.1", port, session);
            w.setVisible(true);
            return w;
        });
    }

    private static void reload(DocumentClientMain win) throws Exception {
        edt(() -> { field(win, "refresh", JButton.class).doClick(); return null; });
        Thread.sleep(60);
        awaitLoaded(win);
    }

    private static void awaitLoaded(DocumentClientMain win) throws Exception {
        await(() -> edt(() -> field(win, "session", Session.class) != null && !field(win, "busy", Boolean.class)),
                "Tải dữ liệu văn bản qua TCP Socket");
    }

    private static void close(DocumentClientMain win) throws Exception {
        edt(() -> { win.dispose(); return null; });
    }

    private static JButton btn(DocumentClientMain win, String name) throws Exception {
        return edt(() -> field(win, name, JButton.class));
    }

    private static <T> T field(Object target, String name, Class<T> type) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(target));
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void await(Condition condition, String label) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < deadline) {
            if (condition.test()) return;
            Thread.sleep(40);
        }
        throw new AssertionError("Timeout: " + label);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        assertions++;
    }
}
