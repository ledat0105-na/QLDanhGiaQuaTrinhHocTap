package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api/auth")
public final class AuthApiController {
    public record LoginRequest(String username, String password) {}
    public record MenuItem(String id, String label) {}
    public record AuthView(String token, long accountId, String name, String role, List<MenuItem> menu) {}

    private final InternshipController auth;

    public AuthApiController(InternshipController auth) { this.auth = auth; }

    @SocketRoute(operation = "CREATE", value = "/login")
    public AuthView login(@SocketBody LoginRequest request) throws SQLException {
        if (request == null || request.password() == null)
            throw SocketFailure.unauthorized("Thông tin đăng nhập không hợp lệ.");
        char[] password = request.password().toCharArray();
        try {
            return view(auth.login(request.username(), password));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    @SocketRoute(operation = "READ", value = "/me")
    public AuthView me(@SocketToken String token) throws SQLException {
        try {
            return view(auth.currentSession(requireToken(token)));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }

    @SocketRoute(operation = "CREATE", value = "/logout")
    public void logout(@SocketToken String token) {
        auth.logout(requireToken(token));
    }

    private static AuthView view(Session session) {
        return new AuthView(session.token(), session.accountId(), session.name(), session.role(), menu(session.role()));
    }

    private static List<MenuItem> menu(String role) {
        var base = switch (role) {
            case "SINH_VIEN" -> List.of(new MenuItem("results", "Điểm và nhận xét"),
                    new MenuItem("registration", "Đăng ký thực tập"),
                    new MenuItem("my-dossiers", "Hồ sơ của tôi"), new MenuItem("documents", "Văn bản và ký duyệt"));
            case "GIANG_VIEN_HUONG_DAN" -> List.of(
                    new MenuItem("assigned", "Hồ sơ được phân công"),
                    new MenuItem("course-grades", "Nhập điểm học phần"), new MenuItem("documents", "Văn bản và ký duyệt"));
            case "NGUOI_HUONG_DAN" -> List.of(new MenuItem("assigned", "Hồ sơ được phân công"),
                    new MenuItem("documents", "Văn bản và ký duyệt"));
            case "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP" ->
                    List.of(new MenuItem("unit-intake", "Tiếp nhận thực tập"));
            case "TRUONG_KHOA" -> List.of(new MenuItem("review", "Duyệt hồ sơ"),
                    new MenuItem("missing-unit", "Hồ sơ thiếu đơn vị"), new MenuItem("rounds", "Duyệt đợt"),
                    new MenuItem("documents", "Văn bản và ký duyệt"));
            case "PHO_KHOA" -> List.of(new MenuItem("review", "Rà soát hồ sơ chuyên môn"),
                    new MenuItem("monitoring", "Theo dõi hồ sơ"));
            case "NHAN_VIEN_DAO_TAO", "GIAO_VU", "PHO_PHONG_DAO_TAO" -> List.of(
                    new MenuItem("rounds", "Kế hoạch và đợt"), new MenuItem("eligibility", "Xét điều kiện"),
                    new MenuItem("intake", "Tiếp nhận và phân công"),
                    new MenuItem("academic-units", "Đơn vị học vụ"),
                    new MenuItem("internship-units", "Đơn vị thực tập"),
                    new MenuItem("students", "Hồ sơ sinh viên"),
                    new MenuItem("grade-review", "Duyệt và công bố điểm"), new MenuItem("grade-stats", "Thống kê điểm"),
                    new MenuItem("notices", "Thông báo và công văn"),
                    new MenuItem("documents", "Văn bản và ký duyệt"));
            case "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV" -> List.of(new MenuItem("monitoring", "Theo dõi hồ sơ"),
                    new MenuItem("notices", "Thông báo và công văn"), new MenuItem("documents", "Văn bản và ký duyệt"));
            case "HANH_CHINH" -> List.of(new MenuItem("documents", "Đóng dấu và phát hành văn bản"));
            case "BAN_GIAM_HIEU" -> List.of(new MenuItem("executive", "Điều hành toàn trường"));
            case "QUAN_TRI" -> List.of(new MenuItem("rounds", "Kế hoạch và đợt"),
                    new MenuItem("eligibility", "Xét điều kiện"), new MenuItem("intake", "Tiếp nhận và phân công"),
                    new MenuItem("monitoring", "Theo dõi hồ sơ"),
                    new MenuItem("academic-units", "Đơn vị học vụ"),
                    new MenuItem("internship-units", "Đơn vị thực tập"),
                    new MenuItem("accounts", "Tài khoản và vai trò"),
                    new MenuItem("students", "Hồ sơ sinh viên"),
                    new MenuItem("grade-review", "Duyệt và công bố điểm"), new MenuItem("notices", "Thông báo và công văn"),
                    new MenuItem("documents", "Văn bản và ký duyệt"),
                    new MenuItem("home-content", "Ảnh trang chủ"));
            default -> List.of(new MenuItem("dossiers", "Hồ sơ"));
        };
        var menu=new java.util.ArrayList<MenuItem>(base);
        if(List.of("GIAO_VU","PHO_KHOA","TRUONG_KHOA","BAN_GIAM_HIEU","NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO").contains(role))menu.add(new MenuItem("school-plans","Kế hoạch và phê duyệt cấp trường"));
        if(!role.equals("HANH_CHINH"))menu.add(new MenuItem("workflow-process","Luồng hồ sơ và bàn giao"));
        if(List.of("GIAO_VU","PHO_KHOA","TRUONG_KHOA","NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","QUAN_TRI").contains(role))menu.add(new MenuItem("preliminary","Đề xuất và xét sơ bộ"));
        if(!List.of("HANH_CHINH","BAN_GIAM_HIEU").contains(role))menu.add(new MenuItem("tracking","Theo dõi và đánh giá"));
        if(role.equals("GIAO_VU"))menu.removeIf(item->List.of("grade-review","grade-stats","eligibility").contains(item.id()));
        return List.copyOf(menu);
    }

    public static String requireToken(String raw) {
        if (raw == null || raw.isBlank()) {
            throw SocketFailure.unauthorized("Cần đăng nhập để tiếp tục.");
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("Bearer ")) {
            trimmed = trimmed.substring(7).trim();
        }
        if (trimmed.isEmpty()) {
            throw SocketFailure.unauthorized("Cần đăng nhập để tiếp tục.");
        }
        return trimmed;
    }
}
