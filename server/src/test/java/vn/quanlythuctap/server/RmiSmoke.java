package vn.quanlythuctap.server;

import java.rmi.registry.LocateRegistry;
import java.time.LocalDate;
import java.time.LocalDateTime;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;

public final class RmiSmoke {
    @FunctionalInterface private interface Operation { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        int registryPort = Integer.parseInt(args[0]);
        int servicePort = Integer.parseInt(args[1]);
        DemoStore store=new DemoStore();
        try (var endpoint = new RmiEndpoint(new InternshipController(store), registryPort, servicePort)) {
            var remote = (InternshipRemote) LocateRegistry.getRegistry("127.0.0.1", registryPort)
                    .lookup(InternshipRemote.NAME);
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
            DemoWorkflowScenario.review(store,record.id(),11);
            remote.decide(head.token(), record.id(), true, "");
            if (!remote.dossiers(student.token())[0].status().equals("CHO_TIEP_NHAN"))
                throw new AssertionError("Sai trạng thái sau duyệt.");
            blocked(() -> remote.decide(head.token(), record.id(), true, ""), "chờ duyệt");
            remote.logout(student.token());
            blocked(() -> remote.dossiers(student.token()), "Phiên đã hết hạn");

            var clerk=remote.login("demo_giaovu","Demo@12345".toCharArray());
            var pdt = remote.login("demo_pdt", "Demo@12345".toCharArray());
            if (remote.departments(pdt.token()).length == 0 || remote.students(pdt.token(), 1).length != 10)
                throw new AssertionError("PĐT không tải được Khoa hoặc danh sách sinh viên.");
            blocked(() -> remote.departments(other.token()), "Vai trò");
            blocked(() -> remote.createPlanRound(other.token(), new InternshipRemote.RoundDraft(1,
                    "Không được phép", "HK1", "2026-2027", "2026-01-01", "2026-05-01",
                    "2026-01-01T08:00:00", "2026-01-31T23:59:00", "2026-05-01T08:00:00", "")), "Vai trò");

            LocalDate today = LocalDate.now();
            LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
            var draft = new InternshipRemote.RoundDraft(1, "RMI smoke " + System.nanoTime(), "Học kỳ 1",
                    "2026-2027", today.toString(), today.plusMonths(4).toString(),
                    now.minusMinutes(2).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")),
                    now.plusDays(30).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")),
                    today.plusMonths(4).atTime(8, 0).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")),
                    "Kiểm tra chức năng PĐT qua RMI");
            var created = remote.createPlanRound(clerk.token(), draft);
            if (created.id() <= 0 || !"NHAP".equals(created.status()))
                throw new AssertionError("PĐT không tạo được đợt mới.");
            remote.changePlanRoundStatus(pdt.token(), created.id(), "CHO_PHE_DUYET");
            new WorkflowExtensions(store,new WorkflowProcessService(store,store.documents(),null)).round(18,created.id(),new WorkflowPipeline.Command("THAM_DINH_KE_HOACH","Rà soát kế hoạch","",null,null,java.util.List.of()));
            remote.changePlanRoundStatus(head.token(), created.id(), "DA_PHE_DUYET");
            remote.changePlanRoundStatus(pdt.token(), created.id(), "MO_DANG_KY");
            if (remote.planRounds(pdt.token()).length < 2)
                throw new AssertionError("Đợt mới không xuất hiện sau khi lưu.");

            var criteria = new InternshipRemote.CriterionDraft[]{
                    new InternshipRemote.CriterionDraft("Tín chỉ tích lũy", "Tối thiểu 90", "105", "Bảng điểm HK1.pdf", true),
                    new InternshipRemote.CriterionDraft("Điểm trung bình", "Tối thiểu 2.0", "2.8", "Bảng điểm tổng hợp.pdf", true)};
            var saved = remote.saveEligibility(pdt.token(), created.id(),
                    new InternshipRemote.EligibilityDraft(1, true, "Đủ điều kiện theo minh chứng.", criteria));
            if (!"DAT".equals(saved.conclusion()) || saved.criteria().length != 2
                    || remote.eligibility(pdt.token(), created.id()).length < 1)
                throw new AssertionError("PĐT không lưu/đọc lại được kết quả xét và minh chứng.");
            blocked(() -> remote.saveEligibility(other.token(), created.id(),
                    new InternshipRemote.EligibilityDraft(3, true, "Sai quyền", criteria)), "Vai trò");
            var qualifiedStudent = remote.login("demo01", "Demo@12345".toCharArray());
            boolean visible = java.util.Arrays.stream(remote.rounds(qualifiedStudent.token()))
                    .anyMatch(round -> round.id() == created.id() && "DAT".equals(round.eligibility()));
            if (!visible) throw new AssertionError("Sinh viên đủ điều kiện chưa thấy đợt đã mở.");
            System.out.println("PASS: RMI đăng nhập/RBAC, PĐT tải danh mục, tạo đợt, gửi duyệt, Trưởng khoa duyệt, mở đăng ký, lưu và đọc lại xét điều kiện/minh chứng.");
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
