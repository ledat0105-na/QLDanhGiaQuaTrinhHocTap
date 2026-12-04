package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.Map;

/** End-to-end TCP Socket smoke test for academic semesters, courses and faculty catalog. */
public final class LopHocPhanApiSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static ApiSmokeSupport api;

    public static void main(String[] args) throws Exception {
        try (ApiSmokeSupport support = new ApiSmokeSupport("demo")) {
            api = support;
            String base = "";
            String staff = login(base, "demo_pdt");
            String student = login(base, "demo01");

            check(request("GET", base + "/api/hoc-ky", null, null).statusCode() == 401,
                    "API học kỳ không yêu cầu đăng nhập.");
            check(request("GET", base + "/api/hoc-ky", student, null).statusCode() == 200,
                    "Sinh viên đăng nhập không xem được danh sách học kỳ.");
            check(request("POST", base + "/api/hoc-ky", student, "{}").statusCode() == 403,
                    "API cho phép sinh viên tạo học kỳ.");
            check(request("POST", base + "/api/hoc-ky", staff, """
                    {"name":"Thiếu mã","schoolYear":"2026-2027",
                     "startDate":"2026-01-01","endDate":"2026-05-01"}
                    """).statusCode() == 400, "Trường học kỳ bắt buộc bị thiếu không trả 400.");

            LocalDate today = LocalDate.now();
            String semesterData = JSON.writeValueAsString(Map.of("code", "SMOKE-" + System.nanoTime(),
                    "name", "Học kỳ kiểm thử", "schoolYear", "2026-2027",
                    "startDate", today.toString(), "endDate", today.plusMonths(4).toString()));
            JsonNode semester = body(request("POST", base + "/api/hoc-ky", staff, semesterData), 200);
            long semesterId = semester.path("id").asLong();
            check(semesterId > 0 && semester.path("status").asText().equals("HOAT_DONG"),
                    "Không tạo được học kỳ.");
            body(request("GET", base + "/api/hoc-ky/" + semesterId, student, null), 200);
            body(request("PUT", base + "/api/hoc-ky/" + semesterId, staff,
                    semesterData.replace("Học kỳ kiểm thử", "Học kỳ đã sửa")), 200);
            ApiSmokeSupport.Reply duplicateSemester = request("POST", base + "/api/hoc-ky", staff, semesterData);
            check(duplicateSemester.statusCode() == 409
                            && JSON.readTree(duplicateSemester.body()).path("message").asText().contains("Mã học kỳ"),
                    "Mã học kỳ trùng không trả 409.");
            check(request("POST", base + "/api/hoc-ky", staff, """
                    {"code":"BAD-DATE","name":"Ngày sai","schoolYear":"2026-2027",
                     "startDate":"2026-13-40","endDate":"2027-01-01"}
                    """).statusCode() == 400, "Ngày sai định dạng không trả 400.");
            check(request("POST", base + "/api/hoc-ky", staff, """
                    {"code":"MISSING-DATE","name":"Thiếu ngày","schoolYear":"2026-2027",
                     "startDate":"2026-01-01"}
                    """).statusCode() == 400, "Ngày bắt buộc bị thiếu không trả 400.");
            check(request("POST", base + "/api/hoc-ky", staff, """
                    {"code":"REVERSED","name":"Ngày ngược","schoolYear":"2026-2027",
                     "startDate":"2027-02-01","endDate":"2027-01-01"}
                    """).statusCode() == 400, "Ngày kết thúc trước ngày bắt đầu không bị chặn.");
            setStatus(base, staff, "/api/hoc-ky/" + semesterId, "NGUNG_HOAT_DONG");
            check(body(request("GET", base + "/api/hoc-ky/" + semesterId, staff, null), 200)
                    .path("status").asText().equals("NGUNG_HOAT_DONG"), "Không ngừng được học kỳ.");
            setStatus(base, staff, "/api/hoc-ky/" + semesterId, "HOAT_DONG");

            JsonNode faculty = body(request("POST", base + "/api/khoa", staff, JSON.writeValueAsString(
                    Map.of("code", "SMK-" + System.nanoTime(), "name", "Khoa kiểm thử"))), 200);
            long facultyId = faculty.path("id").asLong();
            check(facultyId > 0, "Không tạo được khoa.");
            body(request("GET", base + "/api/khoa", student, null), 200);
            body(request("GET", base + "/api/khoa/" + facultyId, student, null), 200);
            String facultyData = JSON.writeValueAsString(Map.of("code", faculty.path("code").asText(),
                    "name", "Khoa đã sửa"));
            body(request("PUT", base + "/api/khoa/" + facultyId, staff, facultyData), 200);
            ApiSmokeSupport.Reply duplicateFaculty = request("POST", base + "/api/khoa", staff, facultyData);
            check(duplicateFaculty.statusCode() == 409
                            && JSON.readTree(duplicateFaculty.body()).path("message").asText().contains("Mã khoa"),
                    "Mã khoa trùng không trả 409.");
            check(request("POST", base + "/api/khoa", staff, "{\"name\":\"Thiếu mã\"}").statusCode() == 400,
                    "Trường khoa bắt buộc bị thiếu không trả 400.");

            JsonNode course = body(request("POST", base + "/api/hoc-phan", staff, JSON.writeValueAsString(
                    Map.of("code", "SMC-" + System.nanoTime(), "name", "Học phần kiểm thử",
                            "credits", 3, "facultyId", facultyId))), 200);
            long courseId = course.path("id").asLong();
            check(courseId > 0 && course.path("credits").asInt() == 3, "Không tạo được học phần.");
            body(request("GET", base + "/api/hoc-phan", student, null), 200);
            body(request("GET", base + "/api/hoc-phan/" + courseId, student, null), 200);
            String courseData = JSON.writeValueAsString(Map.of("code", course.path("code").asText(),
                    "name", "Học phần đã sửa", "credits", 4, "facultyId", facultyId));
            body(request("PUT", base + "/api/hoc-phan/" + courseId, staff, courseData), 200);
            ApiSmokeSupport.Reply duplicateCourse = request("POST", base + "/api/hoc-phan", staff, courseData);
            check(duplicateCourse.statusCode() == 409
                            && JSON.readTree(duplicateCourse.body()).path("message").asText().contains("Mã học phần"),
                    "Mã học phần trùng không trả 409.");
            check(request("POST", base + "/api/hoc-phan", staff, """
                    {"code":"MISSING-FIELD","credits":2,"facultyId":1}
                    """).statusCode() == 400, "Trường học phần bắt buộc bị thiếu không trả 400.");
            check(request("POST", base + "/api/hoc-phan", staff, JSON.writeValueAsString(Map.of(
                    "code", "BAD-CREDIT", "name", "Sai tín chỉ", "credits", 0, "facultyId", facultyId)))
                    .statusCode() == 400, "Số tín chỉ bằng 0 không trả 400.");
            check(request("POST", base + "/api/hoc-phan", staff, """
                    {"code":"DECIMAL-CREDIT","name":"Tín chỉ lẻ","credits":2.5,"facultyId":1}
                    """).statusCode() == 400, "Số tín chỉ không nguyên không trả 400.");
            check(request("POST", base + "/api/hoc-phan", staff, JSON.writeValueAsString(Map.of(
                    "code", "BAD-FACULTY", "name", "Sai khoa", "credits", 2, "facultyId", 999999)))
                    .statusCode() == 400, "Khoa không tồn tại không trả 400.");

            check(request("PUT", base + "/api/khoa/" + facultyId + "/status", staff,
                    "{\"status\":\"NGUNG_HOAT_DONG\"}").statusCode() == 400,
                    "Cho phép ngừng khoa còn học phần hoạt động.");
            setStatus(base, staff, "/api/hoc-phan/" + courseId, "NGUNG_HOAT_DONG");
            setStatus(base, staff, "/api/khoa/" + facultyId, "NGUNG_HOAT_DONG");
            check(request("POST", base + "/api/hoc-phan", staff, JSON.writeValueAsString(Map.of(
                    "code", "STOPPED-FACULTY", "name", "Khoa dừng", "credits", 2, "facultyId", facultyId)))
                    .statusCode() == 400, "Cho phép gắn học phần vào khoa đã ngừng.");
            check(request("PUT", base + "/api/hoc-phan/" + courseId + "/status", staff,
                    "{\"status\":\"HOAT_DONG\"}").statusCode() == 400,
                    "Cho phép kích hoạt học phần thuộc khoa đã ngừng.");
            setStatus(base, staff, "/api/khoa/" + facultyId, "HOAT_DONG");
            setStatus(base, staff, "/api/hoc-phan/" + courseId, "HOAT_DONG");
            setStatus(base, staff, "/api/hoc-phan/" + courseId, "NGUNG_HOAT_DONG");
            setStatus(base, staff, "/api/khoa/" + facultyId, "NGUNG_HOAT_DONG");
            setStatus(base, staff, "/api/khoa/" + facultyId, "HOAT_DONG");

            System.out.println("PASS: CRUD học kỳ/học phần/khoa, mã trùng 409, dữ liệu sai 400, khoa đang dùng, đăng nhập và phân quyền.");
        }
    }

    private static void setStatus(String base, String token, String path, String status) throws Exception {
        body(request("PUT", base + path + "/status", token,
                JSON.writeValueAsString(Map.of("status", status))), 200);
    }

    private static String login(String base, String username) throws Exception {
        JsonNode response = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", username, "password", "Demo@12345"))), 200);
        String token = response.path("token").asText();
        check(!token.isBlank(), "Đăng nhập không trả token.");
        return token;
    }

    private static ApiSmokeSupport.Reply request(String method, String url, String token, String body) throws Exception {
        return api.request(method, url, token, body);
    }

    private static JsonNode body(ApiSmokeSupport.Reply response, int expected) throws Exception {
        expectStatus(response, expected);
        return response.data();
    }

    private static void expectStatus(ApiSmokeSupport.Reply response, int expected) throws Exception {
        check(response.statusCode() == expected, "Mong đợi Socket status " + expected + ", nhận "
                + response.statusCode() + ": " + response.body());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
