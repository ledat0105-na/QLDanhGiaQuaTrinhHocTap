package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;

@RestController
@RequestMapping("/api/auth")
public final class AuthApiController {
    public record LoginRequest(String username, String password) {}
    public record MenuItem(String id, String label) {}
    public record AuthView(String token, long accountId, String name, String role, List<MenuItem> menu) {}

    private final InternshipController auth;

    public AuthApiController(InternshipController auth) { this.auth = auth; }

    @PostMapping("/login")
    public AuthView login(@RequestBody LoginRequest request) throws RemoteException {
        if (request == null || request.password() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Thông tin đăng nhập không hợp lệ.");
        char[] password = request.password().toCharArray();
        try {
            return view(auth.login(request.username(), password));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        } finally {
            java.util.Arrays.fill(password, '\0');
        }
    }

    @GetMapping("/me")
    public AuthView me(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException {
        try {
            return view(auth.currentSession(token(authorization)));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    @PostMapping("/logout")
    public void logout(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException {
        auth.logout(token(authorization));
    }

    private static AuthView view(Session session) {
        return new AuthView(session.token(), session.accountId(), session.name(), session.role(), menu(session.role()));
    }

    private static List<MenuItem> menu(String role) {
        return switch (role) {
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
                    new MenuItem("grade-review", "Duyệt và công bố điểm"),
                    new MenuItem("grade-stats", "Thống kê điểm"), new MenuItem("notices", "Thông báo và công văn"),
                    new MenuItem("documents", "Văn bản và ký duyệt"));
            case "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV" -> List.of(new MenuItem("monitoring", "Theo dõi hồ sơ"),
                    new MenuItem("notices", "Thông báo và công văn"), new MenuItem("documents", "Văn bản và ký duyệt"));
            case "HANH_CHINH" -> List.of(new MenuItem("documents", "Đóng dấu và phát hành văn bản"));
            case "QUAN_TRI" -> List.of(new MenuItem("rounds", "Kế hoạch và đợt"),
                    new MenuItem("eligibility", "Xét điều kiện"), new MenuItem("intake", "Tiếp nhận và phân công"),
                    new MenuItem("monitoring", "Theo dõi hồ sơ"),
                    new MenuItem("academic-units", "Đơn vị học vụ"),
                    new MenuItem("internship-units", "Đơn vị thực tập"),
                    new MenuItem("accounts", "Tài khoản và vai trò"),
                    new MenuItem("students", "Hồ sơ sinh viên"),
                    new MenuItem("grade-review", "Duyệt và công bố điểm"),
                    new MenuItem("grade-stats", "Thống kê điểm"), new MenuItem("notices", "Thông báo và công văn"),
                    new MenuItem("documents", "Văn bản và ký duyệt"),
                    new MenuItem("home-content", "Ảnh trang chủ"));
            default -> List.of(new MenuItem("dossiers", "Hồ sơ"));
        };
    }

    static String token(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() <= 7)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cần đăng nhập để tiếp tục.");
        return authorization.substring(7).trim();
    }
}
