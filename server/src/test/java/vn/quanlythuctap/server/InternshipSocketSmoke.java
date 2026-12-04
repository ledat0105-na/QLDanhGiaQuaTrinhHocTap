package vn.quanlythuctap.server;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipSocketClient;
import vn.quanlythuctap.api.InternshipTypes;
import vn.quanlythuctap.server.model.*;

/** Full TCP Socket smoke test replacing legacy RmiSmoke (zero RMI, zero HTTP). */
public final class InternshipSocketSmoke {
    @FunctionalInterface private interface Operation { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        DemoStore store = new DemoStore();
        try (ApiSmokeSupport support = new ApiSmokeSupport("demo", store)) {
            InternshipSocketClient remote = new InternshipSocketClient("127.0.0.1", support.port());
            blocked(() -> remote.login("sv01", "sai".toCharArray()), "đăng nhập");
            var student = remote.login("sv01", "Demo@12345".toCharArray());
            var other = remote.login("sv02", "Demo@12345".toCharArray());
            var head = remote.login("truongkhoa", "Demo@12345".toCharArray());
            if (!student.student() || !head.facultyHead() || remote.rounds(student.token()).length != 1)
                throw new AssertionError("Sai vai trò hoặc đợt.");
            blocked(() -> remote.submit(other.token(), 1, 1, "Lập trình", ""), "chưa bàn giao");
            remote.submit(student.token(), 1, 1, "Lập trình", "Ứng dụng quản lý");
            blocked(() -> remote.submit(student.token(), 1, 1, "Lập trình", ""), "Đã có hồ sơ");
            var record = remote.dossiers(student.token())[0];
            if (remote.dossiers(other.token()).length != 0) throw new AssertionError("Sai phạm vi hồ sơ.");
            blocked(() -> remote.decide(student.token(), record.id(), true, ""), "Trưởng khoa");
            blocked(() -> remote.decide(head.token(), record.id(), false, ""), "Lý do");
            DemoWorkflowScenario.review(store, record.id(), 11);
            remote.decide(head.token(), record.id(), true, "");
            if (!remote.dossiers(student.token())[0].status().equals("CHO_TIEP_NHAN"))
                throw new AssertionError("Sai trạng thái sau duyệt.");
            blocked(() -> remote.decide(head.token(), record.id(), true, ""), "chờ duyệt");
            remote.logout(student.token());
            blocked(() -> remote.dossiers(student.token()), "Phiên đã hết hạn");

            var clerk = remote.login("demo_giaovu", "Demo@12345".toCharArray());
            var pdt = remote.login("demo_pdt", "Demo@12345".toCharArray());
            if (remote.departments(pdt.token()).length == 0 || remote.students(pdt.token(), 1).length != 10)
                throw new AssertionError("PĐT không tải được Khoa hoặc danh sách sinh viên.");
            blocked(() -> remote.departments(other.token()), "Vai trò");
            blocked(() -> remote.createPlanRound(other.token(), new InternshipTypes.RoundDraft(1,
                    "Không được phép", "HK1", "2026-2027", "2026-01-01", "2026-05-01",
                    "2026-01-01T08:00:00", "2026-01-31T23:59:00", "2026-05-01T08:00:00", "")), "Vai trò");

            LocalDate today = LocalDate.now();
            LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
            var fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
            var draft = new InternshipTypes.RoundDraft(1, "Socket smoke " + System.nanoTime(), "Học kỳ 1",
                    "2026-2027", today.toString(), today.plusMonths(4).toString(),
                    now.minusMinutes(2).format(fmt),
                    now.plusDays(30).format(fmt),
                    today.plusMonths(4).atTime(8, 0).format(fmt),
                    "Kiểm tra chức năng PĐT qua TCP Socket");
            var created = remote.createPlanRound(clerk.token(), draft);
            if (created.id() <= 0 || !"NHAP".equals(created.status()))
                throw new AssertionError("PĐT không tạo được đợt mới.");
            remote.changePlanRoundStatus(pdt.token(), created.id(), "CHO_PHE_DUYET");
            new WorkflowExtensions(store, new WorkflowProcessService(store, store.documents(), null))
                    .round(18, created.id(), new WorkflowPipeline.Command("THAM_DINH_KE_HOACH",
                            "Rà soát kế hoạch", "", null, null, java.util.List.of()));
            remote.changePlanRoundStatus(head.token(), created.id(), "DA_PHE_DUYET");
            remote.changePlanRoundStatus(pdt.token(), created.id(), "MO_DANG_KY");
            if (remote.planRounds(pdt.token()).length < 2)
                throw new AssertionError("Đợt mới không xuất hiện sau khi lưu.");

            var criteria = new InternshipTypes.CriterionDraft[]{
                    new InternshipTypes.CriterionDraft("Tín chỉ tích lũy", "Tối thiểu 90", "105", "Bảng điểm HK1.pdf", true),
                    new InternshipTypes.CriterionDraft("Điểm trung bình", "Tối thiểu 2.0", "2.8", "Bảng điểm tổng hợp.pdf", true)};
            var saved = remote.saveEligibility(pdt.token(), created.id(),
                    new InternshipTypes.EligibilityDraft(1, true, "Đủ điều kiện theo minh chứng.", criteria));
            if (!"DAT".equals(saved.conclusion()) || saved.criteria().length != 2
                    || remote.eligibility(pdt.token(), created.id()).length < 1)
                throw new AssertionError("PĐT không lưu/đọc lại được kết quả xét và minh chứng.");
            blocked(() -> remote.saveEligibility(other.token(), created.id(),
                    new InternshipTypes.EligibilityDraft(3, true, "Sai quyền", criteria)), "Vai trò");
            var qualifiedStudent = remote.login("demo01", "Demo@12345".toCharArray());
            boolean visible = java.util.Arrays.stream(remote.rounds(qualifiedStudent.token()))
                    .anyMatch(round -> round.id() == created.id() && "DAT".equals(round.eligibility()));
            if (!visible) throw new AssertionError("Sinh viên đủ điều kiện chưa thấy đợt đã mở.");
            System.out.println("PASS INTERNSHIP SOCKET: login/RBAC, PĐT catalog, round lifecycle, eligibility/evidence over central TCP Socket.");
        }
    }

    private static void blocked(Operation operation, String expected) throws Exception {
        try {
            operation.run();
        } catch (BusinessException e) {
            if (e.getMessage().contains(expected)) return;
            throw new AssertionError("Lỗi nghiệp vụ khác dự kiến: " + e.getMessage(), e);
        }
        throw new AssertionError("Thao tác chưa bị chặn: " + expected);
    }
}
