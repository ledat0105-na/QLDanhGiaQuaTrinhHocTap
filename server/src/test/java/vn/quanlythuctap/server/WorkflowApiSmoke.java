package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ServerSocket;
import vn.quanlythuctap.server.model.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

/** End-to-end smoke test for the REST auth and registration/assignment workflow on demo storage. */
public final class WorkflowApiSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    public static void main(String[] args) throws Exception {
        int registryPort = freePort();
        int servicePort = freePort();
        while (servicePort == registryPort) servicePort = freePort();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ThucTapApplication.class)
                .run("--server.port=0", "--internship.mode=demo", "--internship.registry-port=" + registryPort,
                        "--internship.service-port=" + servicePort)) {
            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            String base = "http://127.0.0.1:" + port;
            check(request("GET", base + "/", null, null).statusCode() == 200, "Giao diện web không mở.");

            String pdt = login(base, "demo_pdt"),clerk=login(base,"demo_giaovu");
            DemoStore demo=(DemoStore)context.getBean(WorkflowStore.class);
            String head = login(base, "demo_truongkhoa");
            String student = login(base, "demo01");
            String ineligibleStudent = login(base, "demo02");
            String teacher = login(base, "demo_gv");
            login(base, "demo_admin");
            check(request("GET", base + "/api/auth/me", pdt, null).statusCode() == 200, "GET /api/auth/me thất bại.");
            JsonNode studentAuth = body(request("GET", base + "/api/auth/me", student, null), 200);
            check(containsMenuItem(studentAuth.path("menu"), "results"), "Menu sinh viên thiếu mục Điểm và nhận xét.");
            JsonNode grades = body(request("GET", base + "/api/me/ket-qua", student, null), 200);
            check(grades.size() == 1 && grades.get(0).path("score").decimalValue().signum() == 0,
                    "API không trả chính xác kết quả đã công bố có điểm 0.");
            String studentWithoutGrades = login(base, "demo02");
            check(body(request("GET", base + "/api/me/ket-qua", studentWithoutGrades, null), 200).isEmpty(),
                    "Sinh viên chưa có điểm phải nhận danh sách rỗng.");
            expectStatus(request("GET", base + "/api/me/ket-qua", teacher, null), 403,
                    "API điểm cho phép vai trò giảng viên truy cập.");
            check(body(request("GET", base + "/api/departments", pdt, null), 200).size() > 0,
                    "API không trả danh sách Khoa cho màn hình tạo đợt.");
            check(request("POST", base + "/api/rounds", student, "{}").statusCode() == 403,
                    "API chưa chặn sinh viên tạo đợt.");

            LocalDate today = LocalDate.now();
            LocalDateTime now = LocalDateTime.now();
            String roundBody = JSON.writeValueAsString(Map.of(
                    "departmentId", 1, "name", "Smoke test " + System.nanoTime(), "semester", "Học kỳ 1",
                    "schoolYear", "2026-2027", "startDate", today.toString(), "endDate", today.plusMonths(4).toString(),
                    "opensAt", now.minusMinutes(5).format(DATE_TIME), "closesAt", now.plusDays(10).format(DATE_TIME),
                    "reportAt", now.plusMonths(4).format(DATE_TIME), "proposal", "Luồng kiểm thử"));
            JsonNode round = body(request("POST", base + "/api/rounds", clerk, roundBody), 200);
            long roundId = round.path("id").asLong();
            check(roundId > 0 && round.path("status").asText().equals("NHAP"), "Đợt không ở trạng thái NHAP.");
            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", pdt,
                    "{\"status\":\"CHO_PHE_DUYET\"}"), 200, "Gửi duyệt đợt thất bại.");
            new WorkflowExtensions(demo,new WorkflowProcessService(demo,demo.documents(),null)).round(18,roundId,new WorkflowPipeline.Command("THAM_DINH_KE_HOACH","Rà soát kế hoạch","",null,null,java.util.List.of()));
            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", head,
                    "{\"status\":\"DA_PHE_DUYET\"}"), 200, "Trưởng khoa không duyệt được đợt.");
            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", pdt,
                    "{\"status\":\"MO_DANG_KY\"}"), 200, "Mở đăng ký thất bại.");

            String eligibility = """
                {"studentId":1,"eligible":true,"reason":"Đủ điều kiện theo minh chứng mẫu.","criteria":[
                  {"name":"Điều kiện tiên quyết","threshold":"Đã đạt","comparedValue":"Đạt","evidence":"BangDiem.pdf","passed":true},
                  {"name":"Tín chỉ tích lũy","threshold":"Từ 90 tín chỉ","comparedValue":"105 tín chỉ","evidence":"BangDiem-hoc-ky.pdf","passed":true}]}
                """;
            String contradictoryEligibility = """
                {"studentId":1,"eligible":true,"reason":"Kết quả cố tình không khớp.","criteria":[
                  {"name":"Tiêu chí","threshold":"Đạt","comparedValue":"Không đạt","evidence":"BangDiem.pdf","passed":false}]}
                """;
            check(request("POST", base + "/api/rounds/" + roundId + "/eligibility", pdt,
                    contradictoryEligibility).statusCode() == 400, "API chấp nhận kết luận trái với tiêu chí.");
            JsonNode result = body(request("POST", base + "/api/rounds/" + roundId + "/eligibility", pdt, eligibility), 200);
            check(result.path("conclusion").asText().equals("DAT") && result.path("criteria").size() == 2,
                    "Thiếu kết quả xét hoặc minh chứng.");
            check(body(request("GET", base + "/api/rounds", student, null), 200).toString().contains("\"id\":" + roundId),
                    "Sinh viên đủ điều kiện không thấy đợt đang mở.");
            check(body(request("GET", base + "/api/rounds", ineligibleStudent, null), 200).isEmpty(),
                    "Sinh viên không đạt vẫn thấy đợt đăng ký.");

            String dossierBody = JSON.writeValueAsString(Map.of("roundId", roundId, "organisationId", 0,
                    "position", "Thực tập phần mềm", "description", "Hồ sơ không có đơn vị"));
            expectStatus(request("POST", base + "/api/dossiers", student, dossierBody), 200, "Sinh viên nộp hồ sơ thất bại.");
            JsonNode dossiers = body(request("GET", base + "/api/dossiers", head, null), 200);
            JsonNode missing = findByStatus(dossiers, "CHO_GOI_DON_VI");
            long dossierId = missing.path("id").asLong();
            check(dossierId > 0, "Hồ sơ thiếu đơn vị chưa được chuyển tới hàng đợi Trưởng khoa.");

            expectStatus(request("POST", base + "/api/dossiers/" + dossierId + "/advisor", pdt,
                    "{\"advisorAccountId\":11}"), 200, "Phân công GVHD thất bại.");
            expectStatus(request("POST", base + "/api/dossiers/" + dossierId + "/organisation", pdt,
                    "{\"organisationId\":1}"), 200, "Bổ sung đơn vị thất bại.");
            DemoWorkflowScenario.review(demo,dossierId,11);
            expectStatus(request("POST", base + "/api/dossiers/" + dossierId + "/decision", head,
                    "{\"approve\":true,\"reason\":\"\"}"), 200, "Trưởng khoa duyệt hồ sơ thất bại.");
            JsonNode assigned = body(request("GET", base + "/api/dossiers", teacher, null), 200);
            check(findByStatus(assigned, "CHO_TIEP_NHAN").path("advisorName").asText().equals("Giảng viên mẫu"),
                    "GVHD không thấy hồ sơ được phân công.");
            expectStatus(request("POST", base + "/api/dossiers/" + dossierId + "/intake", head, null), 403,
                    "API cho phép Trưởng khoa xác nhận tiếp nhận thay Phòng Đào tạo.");
            DemoWorkflowScenario.issue(demo,dossierId);
            expectStatus(request("POST", base + "/api/dossiers/" + dossierId + "/intake", clerk, null), 200,
                    "Phòng Đào tạo không xác nhận được tiếp nhận hồ sơ.");
            check(findByStatus(body(request("GET", base + "/api/dossiers", teacher, null), 200), "DA_TIEP_NHAN").path("id").asLong() == dossierId,
                    "Trạng thái đã tiếp nhận chưa hiển thị cho GVHD được phân công.");

            var cancelRoundBody = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(roundBody);
            cancelRoundBody.put("name", "Cancel smoke " + System.nanoTime());
            JsonNode cancelledRound = body(request("POST", base + "/api/rounds", clerk,
                    cancelRoundBody.toString()), 200);
            JsonNode cancelled = body(request("PUT", base + "/api/rounds/" + cancelledRound.path("id").asLong()
                    + "/status", clerk, "{\"status\":\"HUY\"}"), 200);
            check(cancelled.path("status").asText().equals("HUY"), "Không hủy được đợt nháp.");

            var rejectRoundBody = (com.fasterxml.jackson.databind.node.ObjectNode) JSON.readTree(roundBody);
            rejectRoundBody.put("name", "Reject smoke " + System.nanoTime());
            JsonNode rejectedRound = body(request("POST", base + "/api/rounds", clerk,
                    rejectRoundBody.toString()), 200);
            long rejectedRoundId = rejectedRound.path("id").asLong();
            expectStatus(request("PUT", base + "/api/rounds/" + rejectedRoundId + "/status", clerk,
                    "{\"status\":\"CHO_PHE_DUYET\"}"), 200, "Gửi duyệt đợt kiểm thử thất bại.");
            expectStatus(request("PUT", base + "/api/rounds/" + rejectedRoundId + "/status", head,
                    "{\"status\":\"TU_CHOI\"}"), 200, "Từ chối đợt kiểm thử thất bại.");
            expectStatus(request("PUT", base + "/api/rounds/" + rejectedRoundId + "/status", pdt,
                    "{\"status\":\"HUY\"}"), 400, "Đợt đã bị từ chối không được hủy tiếp.");

            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", clerk,
                    "{\"status\":\"DONG_DANG_KY\"}"), 200, "Đóng đăng ký thất bại.");
            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", clerk,
                    "{\"status\":\"HUY\"}"), 400, "Không được hủy đợt đã đóng đăng ký.");
            expectStatus(request("PUT", base + "/api/rounds/" + roundId + "/status", clerk,
                    "{\"status\":\"KET_THUC\"}"), 200, "Kết thúc đợt thất bại.");

            expectStatus(request("POST", base + "/api/auth/logout", student, null), 200, "Đăng xuất thất bại.");
            check(request("GET", base + "/api/auth/me", student, null).statusCode() == 401,
                    "Phiên đăng xuất vẫn còn hiệu lực.");
            check(request("POST", base + "/api/auth/login", null,
                    "{\"username\":\"demo01\",\"password\":\"khong-dung\"}").statusCode() == 401,
                    "API không từ chối thông tin đăng nhập sai.");
            System.out.println("PASS: REST login/session/RBAC, tạo-duyệt-mở đợt, lọc đợt đủ điều kiện, xét minh chứng, nộp hồ sơ thiếu đơn vị, phân công GVHD, bổ sung đơn vị, duyệt và tiếp nhận.");
        }
    }

    private static String login(String base, String username) throws Exception {
        JsonNode response = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", username, "password", "Demo@12345"))), 200);
        String token = response.path("token").asText();
        check(!token.isBlank() && response.path("menu").isArray(), "Đăng nhập không trả phiên hoặc menu role.");
        String expectedRole = Map.of("demo_giaovu","GIAO_VU","demo_pdt", "NHAN_VIEN_DAO_TAO", "demo_truongkhoa", "TRUONG_KHOA",
                "demo01", "SINH_VIEN", "demo02", "SINH_VIEN", "demo_gv", "GIANG_VIEN_HUONG_DAN",
                "demo_admin", "QUAN_TRI").get(username);
        check(expectedRole != null && response.path("role").asText().equals(expectedRole),
                "Sai role trả về cho tài khoản " + username + ".");
        return token;
    }

    private static void checkMenus(JsonNode profile, String... expectedItems) {
        var actual = new java.util.HashSet<String>();
        for (JsonNode item : profile.path("menu")) actual.add(item.path("id").asText());
        for (String expected : expectedItems)
            check(actual.contains(expected), "GET /api/auth/me thiếu menu " + expected + " cho role "
                    + profile.path("role").asText() + ".");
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
        expectStatus(response, expected, "API trả trạng thái " + response.statusCode() + ": " + response.body());
        return JSON.readTree(response.body());
    }

    private static void expectStatus(HttpResponse<String> response, int expected, String message) {
        check(response.statusCode() == expected, message + " Trạng thái=" + response.statusCode() + ", body=" + response.body());
    }

    private static JsonNode findByStatus(JsonNode items, String status) {
        for (JsonNode item : items) if (item.path("status").asText().equals(status)) return item;
        throw new AssertionError("Không tìm thấy hồ sơ trạng thái " + status + ".");
    }

    private static boolean containsMenuItem(JsonNode items, String id) {
        for (JsonNode item : items) if (item.path("id").asText().equals(id)) return true;
        return false;
    }

    private static int freePort() throws Exception {
        try (var socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
