package vn.quanlythuctap.server;

import java.rmi.registry.LocateRegistry;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;

public final class RmiSmoke {
    @FunctionalInterface private interface Operation { void run() throws Exception; }

    public static void main(String[] args) throws Exception {
        int registryPort = Integer.parseInt(args[0]);
        int servicePort = Integer.parseInt(args[1]);
        try (var endpoint = new RmiEndpoint(new InternshipController(new DemoStore()), registryPort, servicePort)) {
            var remote = (InternshipRemote) LocateRegistry.getRegistry("127.0.0.1", registryPort)
                    .lookup(InternshipRemote.NAME);
            blocked(() -> remote.login("sv01", "sai".toCharArray()), "đăng nhập");
            var student = remote.login("sv01", "Demo@12345".toCharArray());
            var other = remote.login("sv02", "Demo@12345".toCharArray());
            var head = remote.login("truongkhoa", "Demo@12345".toCharArray());
            if (!student.student() || !head.facultyHead() || remote.rounds(student.token()).length != 1)
                throw new AssertionError("Sai vai trò hoặc đợt.");
            blocked(() -> remote.submit(other.token(), 1, 1, "Lập trình", ""), "Chưa đủ điều kiện");
            remote.submit(student.token(), 1, 1, "Lập trình", "Ứng dụng quản lý");
            blocked(() -> remote.submit(student.token(), 1, 1, "Lập trình", ""), "Đã có hồ sơ");
            var record = remote.dossiers(student.token())[0];
            if (remote.dossiers(other.token()).length != 0) throw new AssertionError("Sai phạm vi hồ sơ.");
            blocked(() -> remote.decide(student.token(), record.id(), true, ""), "Trưởng khoa");
            blocked(() -> remote.decide(head.token(), record.id(), false, ""), "Lý do");
            remote.decide(head.token(), record.id(), true, "");
            if (!remote.dossiers(student.token())[0].status().equals("CHO_TIEP_NHAN"))
                throw new AssertionError("Sai trạng thái sau duyệt.");
            blocked(() -> remote.decide(head.token(), record.id(), true, ""), "chờ duyệt");
            remote.logout(student.token());
            blocked(() -> remote.dossiers(student.token()), "Phiên đã hết hạn");
            System.out.println("PASS: Java RMI qua TCP, đăng nhập, điều kiện, trùng hồ sơ, phân quyền, duyệt, đăng xuất.");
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
