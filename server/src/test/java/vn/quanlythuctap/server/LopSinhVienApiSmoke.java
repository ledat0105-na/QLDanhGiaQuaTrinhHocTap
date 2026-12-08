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

public final class LopSinhVienApiSmoke {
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
            String root = base + "/api/lop-hoc-phan";
            String staff = login(base, "demo_pdt");
            String teacher = login(base, "demo_gv");
            String teacher2 = login(base, "demo_gv2");
            String student = login(base, "demo01");

            check(request("GET", root + "/1/sinh-vien", null, null).statusCode() == 401,
                    "Danh sách sinh viên cho phép truy cập không token.");
            check(request("POST", root + "/1/sinh-vien", null, "[\"SV20250005\"]").statusCode() == 401,
                    "Thêm sinh viên cho phép truy cập không token.");
            check(request("GET", root + "/1/sinh-vien", student, null).statusCode() == 403,
                    "Sinh viên được phép xem danh sách lớp.");

            JsonNode classes = body(request("GET", root, staff, null), 200);
            long firstClass = classId(classes, "CS101-2026-01");
            long secondClass = classId(classes, "CS101-2026-02");
            long closedTestClass = classId(classes, "KT101-2026-01");
            check(findClass(classes, firstClass).path("siSo").asInt() == 1, "Sĩ số khởi tạo lớp thứ nhất sai.");
            body(request("GET", root + "/" + firstClass + "/sinh-vien", teacher, null), 200);
            body(request("GET", root + "/" + secondClass + "/sinh-vien", teacher2, null), 200);
            HttpResponse<String> forbiddenTeacher = request(
                    "GET", root + "/" + firstClass + "/sinh-vien", teacher2, null);
            check(forbiddenTeacher.statusCode() == 403
                            && JSON.readTree(forbiddenTeacher.body()).path("message").asText().contains("không được xem"),
                    "Giảng viên xem được danh sách sinh viên lớp người khác.");

            JsonNode added = body(request("POST", root + "/" + firstClass + "/sinh-vien", staff,
                    "[\"SV20250002\",\"SV20250004\"]"), 200);
            check(added.size() == 3, "Không thêm được nhiều sinh viên cùng lúc.");
            JsonNode student2 = findEnrollment(added, "SV20250002");
            long registrationId = student2.path("registrationId").asLong();
            check(registrationId > 0 && student2.path("studentId").asLong() == 2,
                    "Thiếu khóa đăng ký hoặc sinh viên trong phản hồi.");

            HttpResponse<String> sameClassDuplicate = request("POST", root + "/" + firstClass + "/sinh-vien",
                    staff, "[\"SV20250002\"]");
            check(sameClassDuplicate.statusCode() == 409
                            && JSON.readTree(sameClassDuplicate.body()).path("message").asText().contains("SV20250002"),
                    "Đăng ký trùng lớp không trả 409 kèm mã sinh viên.");
            check(request("POST", root + "/" + firstClass + "/sinh-vien", staff,
                            "[\"SV20250005\",\"SV20250005\"]").statusCode() == 400,
                    "Danh sách mã sinh viên lặp không trả 400.");

            check(request("POST", root + "/" + firstClass + "/sinh-vien", staff,
                            "[\"SV20250005\",\"KHONG-TON-TAI\"]").statusCode() == 400,
                    "Mã sinh viên không tồn tại không trả 400.");
            check(!containsCode(body(request("GET", root + "/" + firstClass + "/sinh-vien", staff, null), 200),
                            "SV20250005"),
                    "Danh sách có thay đổi dù batch chứa một mã sai.");
            check(request("POST", root + "/" + firstClass + "/sinh-vien", staff,
                            "[\"SV20259999\"]").statusCode() == 400,
                    "Sinh viên bảo lưu được phép đăng ký lớp.");

            HttpResponse<String> sameCourseDuplicate = request("POST", root + "/" + secondClass + "/sinh-vien",
                    staff, "[\"SV20250002\"]");
            check(sameCourseDuplicate.statusCode() == 409
                            && JSON.readTree(sameCourseDuplicate.body()).path("message").asText().contains("SV20250002"),
                    "Đăng ký cùng học phần/học kỳ khác lớp không trả 409.");

            JsonNode withdrawn = body(request("PUT", root + "/" + firstClass + "/sinh-vien/2/status", staff,
                    "{\"status\":\"DA_RUT\"}"), 200);
            check(withdrawn.path("status").asText().equals("DA_RUT")
                            && withdrawn.path("registrationId").asLong() == registrationId,
                    "Rút sinh viên đã xóa hoặc thay dòng đăng ký.");
            JsonNode activeList = body(request("GET", root + "/" + firstClass + "/sinh-vien", staff, null), 200);
            check(!containsCode(activeList, "SV20250002"), "Danh sách mặc định có sinh viên đã rút.");
            JsonNode allRows = body(request("GET", root + "/" + firstClass + "/sinh-vien?includeDaRut=true",
                    staff, null), 200);
            check(containsCode(allRows, "SV20250002"), "Không thể xem sinh viên đã rút với quyền thao tác.");
            body(request("POST", root + "/" + secondClass + "/sinh-vien", staff,
                    "[\"SV20250002\"]"), 200);
            check(request("PUT", root + "/" + firstClass + "/sinh-vien/2/status", staff,
                            "{\"status\":\"DANG_HOC\"}").statusCode() == 409,
                    "Cho học lại nhưng không kiểm tra đăng ký cùng học phần/học kỳ.");
            body(request("PUT", root + "/" + secondClass + "/sinh-vien/2/status", staff,
                    "{\"status\":\"DA_RUT\"}"), 200);
            JsonNode reactivated = body(request("POST", root + "/" + firstClass + "/sinh-vien", staff,
                    "[\"SV20250002\"]"), 200);
            JsonNode reactivatedStudent = findEnrollment(reactivated, "SV20250002");
            check(reactivatedStudent.path("registrationId").asLong() == registrationId
                            && reactivatedStudent.path("status").asText().equals("DANG_HOC"),
                    "Thêm lại không kích hoạt đúng dòng đăng ký cũ.");

            check(request("POST", root + "/" + firstClass + "/sinh-vien", teacher,
                            "[\"SV20250005\"]").statusCode() == 403,
                    "Giảng viên được phép thêm sinh viên.");
            check(request("POST", root + "/" + firstClass + "/sinh-vien", student,
                            "[\"SV20250005\"]").statusCode() == 403,
                    "Sinh viên được phép thêm sinh viên.");
            check(request("PUT", root + "/" + firstClass + "/sinh-vien/2/status", teacher,
                            "{\"status\":\"DA_RUT\"}").statusCode() == 403,
                    "Giảng viên được phép rút sinh viên.");

            body(request("PUT", root + "/" + closedTestClass + "/status", staff,
                    "{\"status\":\"NGUNG_HOAT_DONG\"}"), 200);
            check(request("POST", root + "/" + closedTestClass + "/sinh-vien", staff,
                            "[\"SV20250005\"]").statusCode() == 400,
                    "Thêm sinh viên vào lớp đã đóng không trả 400.");
            check(request("PUT", root + "/" + closedTestClass + "/sinh-vien/5/status", staff,
                            "{\"status\":\"DA_RUT\"}").statusCode() == 400,
                    "Rút sinh viên khỏi lớp đã đóng không trả 400.");
            body(request("PUT", root + "/" + closedTestClass + "/status", staff,
                    "{\"status\":\"HOAT_DONG\"}"), 200);

            JsonNode latestClasses = body(request("GET", root, staff, null), 200);
            check(findClass(latestClasses, firstClass).path("siSo").asInt() == 3,
                    "Sĩ số không phản ánh đúng số đăng ký đang học.");
            check(request("GET", root + "/999999/sinh-vien", staff, null).statusCode() == 404,
                    "Lớp không tồn tại không trả 404.");

            System.out.println("PASS: thêm danh sách giao dịch, trùng lớp/học phần 409, hoàn tác batch lỗi,");
            System.out.println("      rút/kích hoạt lại cùng id, sĩ số, trạng thái lớp và phân quyền roster.");
        }
    }

    private static long classId(JsonNode classes, String code) {
        for (JsonNode item : classes) if (item.path("code").asText().equals(code)) return item.path("id").asLong();
        throw new AssertionError("Không tìm thấy lớp mẫu " + code);
    }

    private static JsonNode findClass(JsonNode classes, long id) {
        for (JsonNode item : classes) if (item.path("id").asLong() == id) return item;
        throw new AssertionError("Không tìm thấy lớp id " + id);
    }

    private static JsonNode findEnrollment(JsonNode rows, String code) {
        for (JsonNode item : rows) if (item.path("studentCode").asText().equals(code)) return item;
        throw new AssertionError("Không tìm thấy sinh viên " + code);
    }

    private static boolean containsCode(JsonNode rows, String code) {
        for (JsonNode item : rows) if (item.path("studentCode").asText().equals(code)) return true;
        return false;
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
