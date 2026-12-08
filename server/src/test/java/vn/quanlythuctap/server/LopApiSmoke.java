package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

/**
 * End-to-end smoke test for course-class APIs and role-scoped access.
 */
public final class LopApiSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public static void main(String[] args) throws Exception {
        int registryPort = freePort();
        int servicePort = freePort();
        while (servicePort == registryPort) servicePort = freePort();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ThucTapApplication.class)
                .run("--server.port=0", "--internship.mode=demo", "--internship.registry-port=" + registryPort,
                        "--internship.service-port=" + servicePort)) {
            String base = "http://127.0.0.1:"
                    + ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            String staff = login(base, "demo_pdt");
            String teacher = login(base, "demo_gv");
            String teacher2 = login(base, "demo_gv2");
            String student = login(base, "demo01");
            String root = base + "/api/lop-hoc-phan";

            check(request("GET", root, null, null).statusCode() == 401, "API lớp học phần cho phép truy cập không token.");
            check(request("GET", base + "/api/giang-vien", teacher, null).statusCode() == 403,
                    "Giảng viên được phép xem danh sách tài khoản giảng viên.");
            check(request("GET", root, student, null).statusCode() == 403,
                    "Sinh viên được phép xem danh sách lớp học phần.");
            check(request("POST", root, null, "{}").statusCode() == 401,
                    "API mở lớp không yêu cầu đăng nhập.");

            JsonNode teachers = body(request("GET", base + "/api/giang-vien", staff, null), 200);
            check(teachers.size() == 2, "Danh sách demo không có đủ hai giảng viên hướng dẫn.");
            JsonNode allClasses = body(request("GET", root, staff, null), 200);
            check(allClasses.size() >= 3, "Không có đủ lớp học phần mẫu.");
            JsonNode teacherClasses = body(request("GET", root + "?giangVienId=16", teacher, null), 200);
            check(teacherClasses.size() == 1 && teacherClasses.get(0).path("teacher").path("accountId").asLong() == 11,
                    "Danh sách giảng viên không được lọc theo phiên hoặc bị client ghi đè.");
            JsonNode teacher2Classes = body(request("GET", root, teacher2, null), 200);
            check(teacher2Classes.size() == 1 && teacher2Classes.get(0).path("teacher").path("accountId").asLong() == 16,
                    "Giảng viên thứ hai nhìn thấy lớp không được phân công.");
            long teacherClassId = teacherClasses.get(0).path("id").asLong();
            body(request("GET", root + "/" + teacherClassId, teacher, null), 200);
            HttpResponse<String> forbiddenDetail = request("GET", root + "/" + teacherClassId, teacher2, null);
            check(forbiddenDetail.statusCode() == 403
                            && JSON.readTree(forbiddenDetail.body()).path("message").asText().contains("không được xem"),
                    "Giảng viên xem được chi tiết lớp của người khác hoặc thiếu thông báo.");
            check(request("POST", root, teacher, "{}").statusCode() == 403,
                    "Giảng viên được phép mở lớp học phần.");
            check(request("PUT", root + "/" + teacherClassId, teacher, "{}").statusCode() == 403,
                    "Giảng viên được phép sửa lớp học phần.");
            check(request("PUT", root + "/" + teacherClassId + "/status", teacher,
                            "{\"status\":\"NGUNG_HOAT_DONG\"}").statusCode() == 403,
                    "Giảng viên được phép đóng lớp học phần.");

            JsonNode sample = allClasses.get(0);
            long semesterId = sample.path("semester").path("id").asLong();
            long courseId = sample.path("course").path("id").asLong();
            long facultyId = sample.path("course").path("faculty").path("id").asLong();
            check(body(request("GET", root + "?hocKyId=" + semesterId, staff, null), 200).size() == allClasses.size(),
                    "Lọc theo học kỳ không trả đúng lớp.");
            check(body(request("GET", root + "?hocPhanId=" + courseId, staff, null), 200).size() >= 1,
                    "Lọc theo học phần không trả lớp.");
            check(body(request("GET", root + "?khoaId=" + facultyId, staff, null), 200).size() >= 1,
                    "Lọc theo khoa không trả lớp.");
            check(body(request("GET", root + "?q=CS101-2026-01", staff, null), 200).size() == 1,
                    "Tìm kiếm q không khớp mã lớp.");
            check(body(request("GET", root + "?q=Nh%E1%BA%ADp+m%C3%B4n", staff, null), 200).size() >= 1,
                    "Tìm kiếm q không khớp tên học phần.");

            String code = "SMOKE-" + System.nanoTime();
            String createBody = JSON.writeValueAsString(Map.of("code", code, "hocKyId", semesterId,
                    "hocPhanId", courseId));
            JsonNode created = body(request("POST", root, staff, createBody), 200);
            long createdId = created.path("id").asLong();
            check(createdId > 0 && created.path("status").asText().equals("HOAT_DONG"),
                    "Không tạo được lớp hợp lệ.");
            HttpResponse<String> duplicate = request("POST", root, staff, createBody);
            check(duplicate.statusCode() == 409
                            && JSON.readTree(duplicate.body()).path("message").asText().contains("Mã lớp"),
                    "Mã lớp trùng không trả 409.");
            check(request("POST", root, staff, "{\"code\":\"MISSING\"}").statusCode() == 400,
                    "Thiếu trường lớp học phần không trả 400.");
            check(request("POST", root, staff, JSON.writeValueAsString(Map.of("code", "BAD-SEM",
                            "hocKyId", 999999, "hocPhanId", courseId))).statusCode() == 400,
                    "Học kỳ không tồn tại không trả 400.");
            check(request("POST", root, staff, JSON.writeValueAsString(Map.of("code", "BAD-COURSE",
                            "hocKyId", semesterId, "hocPhanId", 999999))).statusCode() == 400,
                    "Học phần không tồn tại không trả 400.");

            body(request("PUT", root + "/" + createdId, staff,
                    JSON.writeValueAsString(Map.of("code", code + "-EDIT", "hocKyId", semesterId,
                            "hocPhanId", courseId))), 200);
            JsonNode assigned = body(request("PUT", root + "/" + createdId + "/giang-vien", staff,
                    "{\"giangVienId\":16}"), 200);
            check(assigned.path("teacher").path("accountId").asLong() == 16,
                    "Không gán được giảng viên hợp lệ.");
            check(request("PUT", root + "/" + createdId + "/giang-vien", staff,
                            "{\"giangVienId\":12}").statusCode() == 400,
                    "Chấp nhận tài khoản không phải giảng viên.");
            JsonNode unassigned = body(request("PUT", root + "/" + createdId + "/giang-vien", staff,
                    "{\"giangVienId\":null}"), 200);
            check(unassigned.path("teacher").isNull(), "Không bỏ được phân công giảng viên bằng null.");

            check(request("PUT", base + "/api/hoc-ky/" + semesterId + "/status", staff,
                            "{\"status\":\"NGUNG_HOAT_DONG\"}").statusCode() == 400,
                    "Cho phép ngừng học kỳ còn lớp đang hoạt động.");
            check(request("PUT", base + "/api/hoc-phan/" + courseId + "/status", staff,
                            "{\"status\":\"NGUNG_HOAT_DONG\"}").statusCode() == 400,
                    "Cho phép ngừng học phần còn lớp đang hoạt động.");
            body(request("PUT", root + "/" + createdId + "/status", staff,
                    "{\"status\":\"NGUNG_HOAT_DONG\"}"), 200);
            body(request("PUT", root + "/" + createdId + "/status", staff,
                    "{\"status\":\"HOAT_DONG\"}"), 200);

            System.out.println("PASS: mở/sửa lớp, mã trùng 409, lọc, gán/bỏ giảng viên, quyền giảng viên/sinh viên,");
            System.out.println("      tham chiếu không hợp lệ 400, phiên thiếu 401 và chặn ngừng học kỳ/học phần còn lớp hoạt động.");
        }
    }

    private static String login(String base, String username) throws Exception {
        JsonNode response = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", username, "password", "Demo@12345"))), 200);
        String token = response.path("token").asText();
        check(!token.isBlank(), "Đăng nhập không trả token.");
        return token;
    }

    private static HttpResponse<String> request(String method, String url, String token, String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(url));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (body != null) builder.header("Content-Type", "application/json");
        if (method.equals("GET")) builder.GET();
        else if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.method(method, HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode body(HttpResponse<String> response, int expected) throws Exception {
        check(response.statusCode() == expected, "Mong đợi HTTP " + expected + ", nhận "
                + response.statusCode() + ": " + response.body());
        return JSON.readTree(response.body());
    }

    private static int freePort() throws Exception {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
