package vn.quanlythuctap.client;

import com.sun.net.httpserver.HttpServer;
import java.awt.Window;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import vn.quanlythuctap.api.InternshipRemote.Session;

/**
 * Exercises the role-specific Swing workflow screen against a local in-memory HTTP fixture,
 * verifying semantic presence of authorized actions (including Phase 5 intake / unit response)
 * and absence of unauthorized actions across all roles and queues.
 */
public final class WorkflowWindowSmoke {
    private static final String ACT_ASSIGN_ADVISOR = "Phân công GVHD";
    private static final String ACT_INTAKE = "Tiếp nhận hồ sơ (chuyển đơn vị)";
    private static final String ACT_UNIT_DECISION = "Đơn vị phản hồi tiếp nhận";
    private static final String ACT_VERIFY = "Xác minh / duyệt xác nhận";
    private static final String ACT_VONG_1 = "Kiểm tra vòng 1";
    private static final String ACT_TRA_BO_SUNG = "Trả bổ sung";
    private static final String ACT_REVIEW = "Thẩm định cho đi";
    private static final String ACT_APPROVE = "Duyệt cho đi";
    private static final String ACT_REJECT = "Từ chối cho đi";
    private static final String ACT_CHI_DAO_BGH = "Chỉ đạo xử lý";
    private static final String ACT_REPORT = "Nộp báo cáo";
    private static final String ACT_ADJUST = "Đề nghị điều chỉnh / sự cố";
    private static final String ACT_UNIT_CONFIRM = "Xác nhận hoàn thành";
    private static final String ACT_TRA_LAI_TONG_HOP = "Trả tổng hợp";
    private static final String ACT_TONG_HOP_DON_VI = "Tổng hợp đánh giá";

    private static final String PRELIM_DE_XUAT = "Đề xuất sinh viên";
    private static final String PRELIM_DAO_TAO = "Kiểm tra/duyệt học vụ";
    private static final String PRELIM_BAN_GIAO = "Bàn giao Khoa";
    private static final String PRELIM_CTSV = "Kiểm tra/duyệt CTSV";
    private static final String PRELIM_NGOAI_LE = "Xử lý ngoại lệ";

    private static final String PLAN_CAU_HINH = "Cấu hình cấp trường";
    private static final String PLAN_GUI_DUYET = "Gửi Trưởng khoa duyệt";
    private static final String PLAN_TRINH_BGH = "Trình BGH";
    private static final String PLAN_KHAC_PHUC = "Nộp khắc phục";
    private static final String PLAN_MO_DK = "Mở đăng ký";
    private static final String PLAN_RA_SOAT = "Rà soát kế hoạch";
    private static final String PLAN_DUYET = "Duyệt kế hoạch";
    private static final String PLAN_BGH_DUYET = "BGH phê duyệt";
    private static final String PLAN_BGH_TRA = "BGH trả lại";

    private record RoleSpec(
            String name,
            String stage,
            Set<String> dossierRequired,
            Set<String> dossierForbidden,
            Set<String> prelimRequired,
            Set<String> prelimForbidden,
            Set<String> planRequired,
            Set<String> planForbidden
    ) {}

    private static final List<RoleSpec> ROLES = List.of(
            new RoleSpec("NHAN_VIEN_DAO_TAO", "CHO_XAC_MINH",
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_VERIFY),
                    Set.of(ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_BAN_GIAO),
                    Set.of(PRELIM_CTSV, PRELIM_NGOAI_LE),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("PHO_PHONG_DAO_TAO", "CHO_XAC_MINH",
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_VERIFY),
                    Set.of(ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT),
                    Set.of(PRELIM_DAO_TAO, PRELIM_BAN_GIAO, PRELIM_NGOAI_LE),
                    Set.of(PRELIM_DE_XUAT, PRELIM_CTSV),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("NHAN_VIEN_CTSV", "CHO_XAC_MINH",
                    Set.of(ACT_VERIFY),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT),
                    Set.of(PRELIM_DE_XUAT, PRELIM_CTSV),
                    Set.of(PRELIM_DAO_TAO, PRELIM_BAN_GIAO, PRELIM_NGOAI_LE),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("PHO_PHONG_CTSV", "CHO_XAC_MINH",
                    Set.of(ACT_VERIFY),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT),
                    Set.of(PRELIM_CTSV, PRELIM_NGOAI_LE),
                    Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_BAN_GIAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("GIAO_VU", "GIAO_VU_VONG_1",
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_VONG_1, ACT_TRA_BO_SUNG),
                    Set.of(ACT_APPROVE, ACT_UNIT_DECISION, ACT_CHI_DAO_BGH, ACT_REPORT),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_CTSV),
                    Set.of(PLAN_CAU_HINH, PLAN_GUI_DUYET, PLAN_TRINH_BGH, PLAN_KHAC_PHUC, PLAN_MO_DK),
                    Set.of(PLAN_DUYET, PLAN_RA_SOAT, PLAN_BGH_DUYET)),
            new RoleSpec("PHO_KHOA", "CHO_PHO_KHOA",
                    Set.of(ACT_REVIEW),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(PLAN_RA_SOAT), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("TRUONG_KHOA", "CHO_TRUONG_KHOA",
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_APPROVE, ACT_REJECT),
                    Set.of(ACT_INTAKE, ACT_UNIT_DECISION, ACT_VONG_1, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(PLAN_DUYET), Set.of(PLAN_CAU_HINH, PLAN_BGH_DUYET, PLAN_RA_SOAT)),
            new RoleSpec("BAN_GIAM_HIEU", "DANG_THUC_TAP",
                    Set.of(ACT_CHI_DAO_BGH),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(PLAN_BGH_DUYET, PLAN_BGH_TRA), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_MO_DK)),
            new RoleSpec("HANH_CHINH", "DANG_THUC_TAP",
                    Set.of(), Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_CTSV),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("SINH_VIEN", "DANG_THUC_TAP",
                    Set.of(ACT_REPORT, ACT_ADJUST),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_VERIFY, ACT_APPROVE, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_CTSV),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("DON_VI_THUC_TAP", "CHO_DON_VI_XAC_NHAN",
                    Set.of(ACT_UNIT_CONFIRM, ACT_TRA_LAI_TONG_HOP),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("NGUOI_TIEP_NHAN", "DANG_THUC_TAP",
                    Set.of(), Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("NGUOI_QUAN_LY_THUC_TAP", "DANG_THUC_TAP",
                    Set.of(ACT_TONG_HOP_DON_VI, ACT_ADJUST),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_APPROVE, ACT_REPORT, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("NGUOI_HUONG_DAN", "DANG_THUC_TAP",
                    Set.of(ACT_ADJUST),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_TONG_HOP_DON_VI),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("GIANG_VIEN_HUONG_DAN", "DANG_THUC_TAP",
                    Set.of(ACT_ADJUST),
                    Set.of(ACT_ASSIGN_ADVISOR, ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET)),
            new RoleSpec("QUAN_TRI", "DANG_THUC_TAP",
                    Set.of(ACT_ASSIGN_ADVISOR),
                    Set.of(ACT_INTAKE, ACT_UNIT_DECISION, ACT_APPROVE, ACT_REPORT, ACT_VERIFY, ACT_CHI_DAO_BGH),
                    Set.of(), Set.of(PRELIM_DE_XUAT, PRELIM_DAO_TAO, PRELIM_CTSV),
                    Set.of(), Set.of(PLAN_CAU_HINH, PLAN_DUYET, PLAN_BGH_DUYET))
    );

    public static void main(String[] args) throws Exception {
        var counts = new java.util.concurrent.ConcurrentHashMap<String, AtomicInteger>();
        var dossierStatusOverride = new AtomicReference<>("CHO_DUYET");
        var dossierStageOverride = new AtomicReference<String>(null);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try {
            server.createContext("/api/quy-trinh/ho-so", e -> {
                String role = e.getRequestHeaders().getFirst("Authorization").replace("Bearer ", "");
                String st = dossierStatusOverride.get();
                String stage = dossierStageOverride.get() != null ? dossierStageOverride.get() : stage(role);
                String json = "[{\"dossier\":{\"id\":1,\"studentCode\":\"SV001\",\"studentName\":\"Sinh viên kiểm thử\",\"status\":\"" + st
                        + "\"},\"process\":{\"values\":{\"stage\":\"" + stage + "\"},\"transfers\":[]}}]";
                respond(e, json);
                counts.computeIfAbsent(role + "/ho-so", k -> new AtomicInteger()).incrementAndGet();
            });
            server.createContext("/api/quy-trinh/so-bo", e -> {
                String role = e.getRequestHeaders().getFirst("Authorization").replace("Bearer ", "");
                respond(e, "[{\"student\":{\"studentId\":1,\"studentCode\":\"SV001\",\"fullName\":\"Sinh viên kiểm thử\"},\"process\":{\"values\":{\"stage\":\""
                        + stage(role) + "\"},\"transfers\":[]}}]");
                counts.computeIfAbsent(role + "/so-bo", k -> new AtomicInteger()).incrementAndGet();
            });
            server.createContext("/api/quy-trinh/dot", e -> {
                String role = e.getRequestHeaders().getFirst("Authorization").replace("Bearer ", "");
                respond(e, "[{\"id\":1,\"name\":\"Đợt kiểm thử\",\"status\":\"NHAP\",\"process\":{\"values\":{\"stage\":\""
                        + stage(role) + "\"},\"transfers\":[]}}]");
                counts.computeIfAbsent(role + "/dot", k -> new AtomicInteger()).incrementAndGet();
            });
            server.start();
            String base = "http://127.0.0.1:" + server.getAddress().getPort();

            // 1) Semantic RBAC checks across all 16 roles and all 3 work queues
            for (var role : ROLES) {
                var actor = new Session(role.name(), 1, role.name(), role.name(),
                        role.name().equals("SINH_VIEN"), role.name().equals("TRUONG_KHOA"));
                JFrame window = edt(() -> {
                    var w = new WorkflowWindow(actor, base);
                    w.setVisible(true);
                    return w;
                });
                try {
                    await(() -> edt(() -> rows(window) == 1), "Tải hồ sơ " + role.name());
                    assertActions("ho-so / " + role.name(), edt(() -> actionLabels(window)),
                            role.dossierRequired(), role.dossierForbidden());

                    switchAndAssert(window, 1, role, "so-bo", role.prelimRequired(), role.prelimForbidden(), counts);
                    switchAndAssert(window, 2, role, "dot", role.planRequired(), role.planForbidden(), counts);
                } finally {
                    edt(() -> { window.dispose(); return null; });
                }
            }

            // 2) Phase 5 "Tiếp nhận hồ sơ" (CHO_TIEP_NHAN): ONLY GIAO_VU sees ACT_INTAKE
            dossierStatusOverride.set("CHO_TIEP_NHAN");
            dossierStageOverride.set("CHO_TIEP_NHAN");
            for (var roleName : List.of("GIAO_VU", "SINH_VIEN", "HANH_CHINH", "NHAN_VIEN_DAO_TAO",
                    "TRUONG_KHOA", "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP",
                    "GIANG_VIEN_HUONG_DAN", "BAN_GIAM_HIEU", "QUAN_TRI")) {
                Set<String> actual = loadDossierActionsForRole(roleName, base);
                if ("GIAO_VU".equals(roleName)) {
                    assertActions("CHO_TIEP_NHAN / " + roleName, actual, Set.of(ACT_INTAKE), Set.of(ACT_UNIT_DECISION, ACT_APPROVE));
                } else {
                    assertActions("CHO_TIEP_NHAN / " + roleName, actual, Set.of(), Set.of(ACT_INTAKE, ACT_UNIT_DECISION));
                }
            }

            // 3) Phase 5 "Đơn vị phản hồi tiếp nhận" (DA_TIEP_NHAN): ONLY DON_VI_THUC_TAP / NGUOI_TIEP_NHAN / NGUOI_QUAN_LY_THUC_TAP
            dossierStatusOverride.set("DA_TIEP_NHAN");
            dossierStageOverride.set("DA_TIEP_NHAN");
            Set<String> unitDecisionAllowed = Set.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
            for (var roleName : List.of("DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP",
                    "GIAO_VU", "SINH_VIEN", "HANH_CHINH", "NHAN_VIEN_DAO_TAO", "TRUONG_KHOA",
                    "GIANG_VIEN_HUONG_DAN", "BAN_GIAM_HIEU", "QUAN_TRI")) {
                Set<String> actual = loadDossierActionsForRole(roleName, base);
                if (unitDecisionAllowed.contains(roleName)) {
                    assertActions("DA_TIEP_NHAN / " + roleName, actual, Set.of(ACT_UNIT_DECISION), Set.of(ACT_INTAKE, ACT_APPROVE));
                } else {
                    assertActions("DA_TIEP_NHAN / " + roleName, actual, Set.of(), Set.of(ACT_UNIT_DECISION, ACT_INTAKE));
                }
            }

            System.out.println("PASS WORKFLOW SWING UI SMOKE: " + ROLES.size()
                    + " roles verified semantically across 3 queues + Phase 5 intake/unit-decision RBAC.");
        } finally {
            try {
                edt(() -> { for (Window w : Window.getWindows()) w.dispose(); return null; });
            } catch (Exception ignored) {}
            server.stop(0);
        }
    }

    private static Set<String> loadDossierActionsForRole(String roleName, String base) throws Exception {
        var actor = new Session(roleName, 1, roleName, roleName,
                "SINH_VIEN".equals(roleName), "TRUONG_KHOA".equals(roleName));
        JFrame window = edt(() -> {
            var w = new WorkflowWindow(actor, base);
            w.setVisible(true);
            return w;
        });
        try {
            await(() -> edt(() -> rows(window) == 1), "Tải hồ sơ trạng thái đặc thù cho " + roleName);
            return edt(() -> actionLabels(window));
        } finally {
            edt(() -> { window.dispose(); return null; });
        }
    }

    private static void switchAndAssert(
            JFrame window,
            int mode,
            RoleSpec role,
            String endpoint,
            Set<String> required,
            Set<String> forbidden,
            Map<String, AtomicInteger> counts
    ) throws Exception {
        String key = role.name() + "/" + endpoint;
        int before = counts.computeIfAbsent(key, k -> new AtomicInteger()).get();
        edt(() -> { field(window, "mode", JComboBox.class).setSelectedIndex(mode); return null; });
        await(() -> counts.get(key).get() > before && edt(() -> rows(window) == 1
                        && !((javax.swing.JLabel) field(window, "message", javax.swing.JLabel.class)).getText().startsWith("Đang xử lý")),
                "Tải " + endpoint + " cho " + role.name());
        Set<String> actual = edt(() -> actionLabels(window));
        assertActions(endpoint + " / " + role.name(), actual, required, forbidden);
    }

    private static void assertActions(String context, Set<String> actual, Set<String> required, Set<String> forbidden) {
        for (String req : required) {
            check(actual.contains(req), "Thiếu thao tác bắt buộc [" + req + "] tại " + context + " (thực tế: " + actual + ")");
        }
        for (String forb : forbidden) {
            check(!actual.contains(forb), "Lộ thao tác không được phép [" + forb + "] tại " + context + " (thực tế: " + actual + ")");
        }
        if (required.isEmpty() && !"CHO_TIEP_NHAN / BAN_GIAM_HIEU".equals(context)
                && !"DA_TIEP_NHAN / BAN_GIAM_HIEU".equals(context)) {
            check(actual.isEmpty(), "Kỳ vọng không có thao tác tại " + context + " nhưng có: " + actual);
        }
    }

    private static String stage(String role) {
        return ROLES.stream().filter(r -> r.name().equals(role)).findFirst().orElseThrow().stage();
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, String body) throws java.io.IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        try (var out = exchange.getResponseBody()) { out.write(bytes); }
    }

    private static int rows(JFrame w) throws Exception {
        return ((List<?>) field(w, "rows", List.class)).size();
    }

    private static Set<String> actionLabels(JFrame w) throws Exception {
        JComboBox<?> box = field(w, "actions", JComboBox.class);
        Set<String> labels = new LinkedHashSet<>();
        for (int i = 0; i < box.getItemCount(); i++) {
            Object item = box.getItemAt(i);
            if (item != null) labels.add(item.toString());
        }
        return labels;
    }

    private static <T> T field(Object target, String name, Class<T> type) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(target));
    }

    private static <T> T edt(Callable<T> action) throws Exception {
        var task = new FutureTask<>(action);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    private static void await(Callable<Boolean> condition, String label) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (System.nanoTime() < end) {
            if (condition.call()) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timeout: " + label);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
