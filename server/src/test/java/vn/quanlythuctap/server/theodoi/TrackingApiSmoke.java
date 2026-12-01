package vn.quanlythuctap.server.theodoi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import vn.quanlythuctap.server.ThucTapApplication;

/** Kiểm thử tự động độc lập cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03 - Trương Văn Trà). */
public final class TrackingApiSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public static void main(String[] args) throws Exception {
        int registryPort = freePort();
        int servicePort = freePort();
        while (servicePort == registryPort) servicePort = freePort();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ThucTapApplication.class)
                .run("--server.port=0", "--internship.mode=demo", "--internship.registry-port=" + registryPort,
                        "--internship.service-port=" + servicePort)) {
            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            String base = "http://127.0.0.1:" + port;

            expectStatus(request("GET", base + "/theodoi/index.html", null, null), 200, "Không tải được trang /theodoi/index.html.");
            expectStatus(request("GET", base + "/theodoi/theodoi.js", null, null), 200, "Không tải được /theodoi/theodoi.js.");

            String sv01 = login(base, "demo01");
            String sv03 = login(base, "demo03");
            String sv04 = login(base, "demo04");
            String gv = login(base, "demo_gv");
            String ctsv = login(base, "demo_ctsv");
            String truongKhoa = login(base, "demo_truongkhoa");
            String pdt = login(base, "demo_pdt");
            String admin = login(base, "demo_admin");

            // Cách ly quyền đọc giữa các sinh viên và hồ sơ không được phân công
            expectStatus(request("GET", base + "/api/tracking/dossiers/101/logs", sv01, null), 400,
                    "Sinh viên khác vẫn đọc được nhật ký hồ sơ #101.");
            expectStatus(request("GET", base + "/api/tracking/dossiers/103/schedules", gv, null), 400,
                    "Người không được phân công vẫn đọc được lịch biểu hồ sơ #103.");

            // TD-01: KT18 - chặn ngày kết thúc trước ngày bắt đầu khi tạo & sửa lịch
            LocalDate today = LocalDate.now();
            String badSchedule = JSON.writeValueAsString(Map.of(
                    "startDate", today.plusDays(5).toString(), "endDate", today.plusDays(1).toString(),
                    "task", "Nhiệm vụ sai ngày", "expectedDeliverable", "Không hợp lệ", "status", "DU_KIEN"));
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/schedules", gv, badSchedule), 400,
                    "KT18: Không chặn tạo lịch có ngày kết thúc trước ngày bắt đầu.");

            // TD-01: Tạo 2 mốc lịch chồng ngày trên hồ sơ #102
            JsonNode sch1 = body(request("POST", base + "/api/tracking/dossiers/102/schedules", gv,
                    JSON.writeValueAsString(Map.of(
                            "startDate", today.toString(), "endDate", today.plusDays(7).toString(),
                            "task", "Xây dựng API nhật ký", "expectedDeliverable", "API + test", "status", "DANG_THUC_HIEN"))), 200);
            JsonNode sch2 = body(request("POST", base + "/api/tracking/dossiers/102/schedules", gv,
                    JSON.writeValueAsString(Map.of(
                            "startDate", today.toString(), "endDate", today.plusDays(7).toString(),
                            "task", "Viết giao diện chuyên cần", "expectedDeliverable", "Web UI", "status", "DANG_THUC_HIEN"))), 200);
            long sch1Id = sch1.path("id").asLong();
            long sch2Id = sch2.path("id").asLong();

            expectStatus(request("PUT", base + "/api/tracking/schedules/" + sch1Id, gv, badSchedule), 400,
                    "KT18: Không chặn cập nhật lịch sai khoảng ngày.");
            JsonNode updatedSch = body(request("PUT", base + "/api/tracking/schedules/" + sch2Id, gv,
                    JSON.writeValueAsString(Map.of(
                            "startDate", today.toString(), "endDate", today.plusDays(7).toString(),
                            "task", "Viết giao diện chuyên cần", "expectedDeliverable", "Web UI hoàn chỉnh", "status", "HOAN_THANH"))), 200);
            check("HOAN_THANH".equals(updatedSch.path("status").asText()), "Cập nhật trạng thái mốc lịch thất bại.");

            // TD-01: Sinh viên demo04 ghi 2 nhật ký CÙNG NGÀY trên 2 mốc lịch chồng nhau
            JsonNode log1 = body(request("POST", base + "/api/tracking/dossiers/102/logs", sv04,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch1Id, "date", today.toString(),
                            "content", "Cài đặt endpoint tạo nhật ký", "result", "Hoàn thành API",
                            "checkIn", today + "T08:00:00", "checkOut", today + "T12:00:00",
                            "evidence", "/minh-chung/log1.pdf"))), 200);
            JsonNode log2 = body(request("POST", base + "/api/tracking/dossiers/102/logs", sv04,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch2Id, "date", today.toString(),
                            "content", "Hoàn thiện bảng chuyên cần", "result", "Hiển thị đủ số liệu",
                            "checkIn", today + "T13:30:00", "checkOut", today + "T17:30:00",
                            "evidence", "/minh-chung/log2.pdf"))), 200);
            long log1Id = log1.path("id").asLong();
            long log2Id = log2.path("id").asLong();

            // KT19: Chặn nhật ký trùng (id_lich, ngay)
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/logs", sv04,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch1Id, "date", today.toString(),
                            "content", "Trùng ngày", "result", "Trùng ngày", "evidence", ""))), 400,
                    "KT19: Không chặn nhật ký trùng (id_lich, ngay).");

            // Sinh viên khác không sửa được nhật ký; chủ hồ sơ sửa được khi chưa xác nhận
            expectStatus(request("PUT", base + "/api/tracking/logs/" + log1Id, sv03,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch1Id, "date", today.toString(),
                            "content", "Sửa trái phép", "result", "Không hợp lệ", "evidence", ""))), 400,
                    "Sinh viên khác vẫn sửa được nhật ký của demo04.");
            JsonNode editedLog = body(request("PUT", base + "/api/tracking/logs/" + log1Id, sv04,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch1Id, "date", today.toString(),
                            "content", "Cài đặt endpoint tạo và sửa nhật ký", "result", "Hoàn thành API + test",
                            "checkIn", today + "T08:00:00", "checkOut", today + "T12:00:00",
                            "evidence", "/minh-chung/log1-v2.pdf"))), 200);
            check(editedLog.path("evidence").asText().contains("v2"), "Cập nhật nhật ký nháp thất bại.");

            // KT20: Người không được phân công (demo_gv đối với hồ sơ #103, log #105) không xác nhận được nhật ký
            expectStatus(request("POST", base + "/api/tracking/logs/105/confirm", gv,
                    "{\"attendanceStatus\":\"CO_MAT\",\"comment\":\"Xác nhận trái phép\"}"), 400,
                    "KT20: Người không được phân công vẫn xác nhận được nhật ký #105.");

            // Người được phân công (demo_gv với hồ sơ #102) xác nhận 2 dòng cùng ngày -> KT17: chỉ tính 1 ngày công
            expectStatus(request("POST", base + "/api/tracking/logs/" + log1Id + "/confirm", gv,
                    "{\"attendanceStatus\":\"CO_MAT\",\"comment\":\"Tốt\"}"), 200, "Xác nhận nhật ký 1 thất bại.");
            expectStatus(request("PUT", base + "/api/tracking/logs/" + log1Id, sv04,
                    JSON.writeValueAsString(Map.of(
                            "scheduleId", sch1Id, "date", today.toString(),
                            "content", "Sửa sau xác nhận", "result", "Không hợp lệ", "evidence", ""))), 400,
                    "Cho phép sinh viên tự sửa nhật ký đã được xác nhận.");
            expectStatus(request("POST", base + "/api/tracking/logs/" + log2Id + "/confirm", gv,
                    "{\"attendanceStatus\":\"CO_MAT\",\"comment\":\"Tốt\"}"), 200, "Xác nhận nhật ký 2 thất bại.");

            JsonNode att = body(request("GET", base + "/api/tracking/dossiers/102/logs", sv04, null), 200).path("attendance");
            check(att.path("totalEntries").asInt() == 2 && att.path("totalDistinctDays").asInt() == 1
                    && att.path("presentDays").asInt() == 1,
                    "KT17: Chuyên cần bị đếm trùng ngày: " + att);

            // TD-02: KT21 - Sự cố (SV báo -> chặn SV tự đóng -> chặn đóng thiếu hướng xử lý -> đóng hợp lệ)
            JsonNode incident = body(request("POST", base + "/api/tracking/dossiers/102/incidents", sv04,
                    "{\"eventType\":\"SU_CO\",\"content\":\"Chưa cấp quyền tài khoản staging\"}"), 200);
            long incidentId = incident.path("id").asLong();
            check("MO".equals(incident.path("status").asText()), "Sự cố mới chưa ở trạng thái MO.");
            expectStatus(request("PUT", base + "/api/tracking/incidents/" + incidentId, sv04,
                    "{\"status\":\"DA_XU_LY\",\"resolution\":\"Tự đóng\"}"), 403, "Sinh viên vẫn tự đóng được sự cố.");
            expectStatus(request("PUT", base + "/api/tracking/incidents/" + incidentId, ctsv,
                    "{\"assigneeAccountId\":13,\"status\":\"DA_XU_LY\",\"resolution\":\"\"}"), 400,
                    "KT21: Cho phép đóng sự cố khi chưa ghi hướng xử lý.");
            JsonNode closedIncident = body(request("PUT", base + "/api/tracking/incidents/" + incidentId, ctsv,
                    "{\"assigneeAccountId\":13,\"status\":\"DA_XU_LY\",\"resolution\":\"Đã cấp quyền staging và xác nhận hoạt động\"}"), 200);
            check("DA_XU_LY".equals(closedIncident.path("status").asText()), "Không đóng được sự cố hợp lệ.");

            // KT25: Tổng hợp tiến độ đếm theo hồ sơ duy nhất (3 hồ sơ mẫu)
            JsonNode progress = body(request("GET", base + "/api/tracking/progress", truongKhoa, null), 200);
            check(progress.path("totalDossiers").asInt() == 3,
                    "KT25: Tổng số hồ sơ bị cộng lặp: " + progress.path("totalDossiers"));

            // TD-03: DG01 & KT23 - Chặn trọng số sai 100%, điểm vượt mức tối đa, tiêu chí sai đợt, thiếu tiêu chí
            expectStatus(request("POST", base + "/api/tracking/rounds/1/criteria", truongKhoa,
                    JSON.writeValueAsString(Map.of("criteria", List.of(
                            Map.of("name", "Tiêu chí 1", "maxScore", 10, "weight", 40, "order", 1),
                            Map.of("name", "Tiêu chí 2", "maxScore", 10, "weight", 40, "order", 2))))), 400,
                    "DG01: Không chặn tổng trọng số khác 100%.");
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/evaluations/score", gv,
                    JSON.writeValueAsString(Map.of("generalComment", "Vượt mức", "submit", true,
                            "scores", List.of(Map.of("criterionId", 101, "score", 12.0, "comment", "Vượt 10"))))), 400,
                    "KT23: Chấp nhận điểm vượt điểm tối đa.");
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/evaluations/score", gv,
                    JSON.writeValueAsString(Map.of("generalComment", "Sai đợt", "submit", true,
                            "scores", List.of(Map.of("criterionId", 9999, "score", 8.0, "comment", "Đợt khác"))))), 400,
                    "KT23: Chấp nhận tiêu chí thuộc đợt khác.");
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/evaluations/score", gv,
                    JSON.writeValueAsString(Map.of("generalComment", "Thiếu tiêu chí", "submit", true,
                            "scores", List.of(Map.of("criterionId", 101, "score", 8.0, "comment", "Thiếu"))))), 400,
                    "Cho nộp phiếu điểm thiếu tiêu chí.");

            // Nộp phiếu điểm hợp lệ (9*0.2 + 8.5*0.3 + 8.0*0.3 + 9.5*0.2 = 8.65)
            JsonNode scoreSheet = body(request("POST", base + "/api/tracking/dossiers/102/evaluations/score", gv,
                    JSON.writeValueAsString(Map.of(
                            "generalComment", "Hoàn thành tốt các tiêu chí", "submit", true,
                            "scores", List.of(
                                    Map.of("criterionId", 101, "score", 9.0, "comment", "Chuyên cần tốt"),
                                    Map.of("criterionId", 102, "score", 8.5, "comment", "Kỹ năng khá"),
                                    Map.of("criterionId", 103, "score", 8.0, "comment", "Sản phẩm đạt yêu cầu"),
                                    Map.of("criterionId", 104, "score", 9.5, "comment", "Trình bày rõ ràng"))))), 200);
            check("8.65".equals(scoreSheet.path("computedScore").asText()),
                    "Điểm quy đổi không khớp 8.65: " + scoreSheet.path("computedScore"));

            // KT22: Mới có phiếu điểm, chưa có phiếu nhận xét -> chặn xác nhận hoàn thành
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/result/unit-confirm", admin,
                    "{\"note\":\"Thử xác nhận khi thiếu phiếu nhận xét\"}"), 400,
                    "KT22: Cho xác nhận hoàn thành khi thiếu phiếu nhận xét.");

            // Nộp phiếu nhận xét độc lập (không gắn dòng điểm)
            JsonNode commentSheet = body(request("POST", base + "/api/tracking/dossiers/102/evaluations/comment", gv,
                    "{\"generalComment\":\"Sinh viên có thái độ tốt và chủ động hoàn thành nhiệm vụ.\",\"submit\":true}"), 200);
            check("NHAN_XET".equals(commentSheet.path("sheetType").asText()) && commentSheet.path("scores").isEmpty(),
                    "Phiếu nhận xét không độc lập với dòng điểm.");

            // KT24: Chặn Phòng ĐT ghi nhận trước khi Đơn vị xác nhận & Khoa duyệt
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/result/academic-record", pdt,
                    "{\"note\":\"Thử ghi nhận sớm\"}"), 400, "KT24: Cho phép PĐT ghi nhận trước khi đơn vị xác nhận.");

            // Nấc 1: Đơn vị xác nhận -> CHO_PHE_DUYET_KHOA
            JsonNode unitRes = body(request("POST", base + "/api/tracking/dossiers/102/result/unit-confirm", admin,
                    "{\"note\":\"Đơn vị xác nhận hoàn thành\"}"), 200);
            check("CHO_PHE_DUYET_KHOA".equals(unitRes.path("status").asText()) && "8.65".equals(unitRes.path("finalScore").asText()),
                    "Sai trạng thái/điểm sau xác nhận đơn vị: " + unitRes);
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/result/academic-record", pdt,
                    "{\"note\":\"Thử ghi nhận khi Khoa chưa duyệt\"}"), 400, "KT24: Cho phép PĐT ghi nhận khi Khoa chưa duyệt.");

            // Nấc 2: Khoa trả lại (TRA_LAI) -> Đơn vị xác nhận lại -> Trưởng khoa phê duyệt (CHO_GHI_NHAN)
            JsonNode returned = body(request("POST", base + "/api/tracking/dossiers/102/result/faculty-approve", truongKhoa,
                    "{\"approve\":false,\"reason\":\"Bổ sung ghi chú xác nhận\"}"), 200);
            check("TRA_LAI".equals(returned.path("status").asText()), "Trả lại kết quả không chuyển TRA_LAI.");
            expectStatus(request("POST", base + "/api/tracking/dossiers/102/result/unit-confirm", admin,
                    "{\"note\":\"Đã bổ sung đầy đủ\"}"), 200, "Không xác nhận lại được sau khi trả lại.");
            JsonNode facultyRes = body(request("POST", base + "/api/tracking/dossiers/102/result/faculty-approve", truongKhoa,
                    "{\"approve\":true,\"reason\":\"Đạt yêu cầu chuyên môn\"}"), 200);
            check("CHO_GHI_NHAN".equals(facultyRes.path("status").asText()), "Sai trạng thái sau Khoa phê duyệt.");

            // Khóa tiêu chí của đợt đã có phiếu điểm
            expectStatus(request("POST", base + "/api/tracking/rounds/1/criteria", truongKhoa,
                    JSON.writeValueAsString(Map.of("criteria", List.of(
                            Map.of("name", "Tiêu chí mới", "maxScore", 10, "weight", 100, "order", 1))))), 400,
                    "DG01: Vẫn cho ghi đè tiêu chí sau khi đã chấm điểm.");

            // Nấc 3: Phòng Đào tạo ghi nhận -> DA_GHI_NHAN
            JsonNode finalRes = body(request("POST", base + "/api/tracking/dossiers/102/result/academic-record", pdt,
                    "{\"note\":\"Đã ghi nhận điểm học phần thực tập\"}"), 200);
            check("DA_GHI_NHAN".equals(finalRes.path("status").asText()) && "DAT".equals(finalRes.path("conclusion").asText()),
                    "Sai kết quả sau ghi nhận học vụ: " + finalRes);

            // Sinh viên xem kết quả chính thức & lịch sử đầy đủ
            JsonNode studentBundle = body(request("GET", base + "/api/tracking/dossiers/102/evaluations", sv04, null), 200);
            check("DA_GHI_NHAN".equals(studentBundle.path("result").path("status").asText()),
                    "Sinh viên không thấy kết quả chính thức.");
            JsonNode history = body(request("GET", base + "/api/tracking/dossiers/102/history", truongKhoa, null), 200);
            check(history.size() >= 8, "Lịch sử xử lý chưa ghi đủ các bước.");

            System.out.println("PASS: Phân hệ Theo dõi & Đánh giá độc lập (TD-01, TD-02, TD-03 | KT17-KT25, DG01).");
        }
    }

    private static String login(String base, String username) throws Exception {
        JsonNode response = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", username, "password", "Demo@12345"))), 200);
        String token = response.path("token").asText();
        check(!token.isBlank(), "Đăng nhập thất bại cho " + username);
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
        expectStatus(response, expected, "API trả trạng thái " + response.statusCode() + ": " + response.body());
        return JSON.readTree(response.body());
    }

    private static void expectStatus(HttpResponse<String> response, int expected, String message) {
        check(response.statusCode() == expected, message + " (HTTP " + response.statusCode() + ", body=" + response.body() + ")");
    }

    private static int freePort() throws Exception {
        try (var socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
