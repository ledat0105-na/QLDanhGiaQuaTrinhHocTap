package vn.quanlythuctap.server.duyetcongbo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import vn.quanlythuctap.server.ThucTapApplication;

/** Kiểm thử tự động độc lập cho phân hệ Duyệt & Công bố bảng điểm (TRA-01, TRA-02, TRA-03 - Trương Văn Trà). */
public final class DuyetCongBoApiSmoke {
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
            String root = base + "/api/duyet-cong-bo";

            // 0. Kiểm tra giao diện tĩnh độc lập được phục vụ bình thường
            expectStatus(request("GET", base + "/duyetcongbo/index.html", null, null), 200,
                    "Không tải được trang /duyetcongbo/index.html.");
            expectStatus(request("GET", base + "/duyetcongbo/duyetcongbo.css", null, null), 200,
                    "Không tải được /duyetcongbo/duyetcongbo.css.");
            expectStatus(request("GET", base + "/duyetcongbo/duyetcongbo.js", null, null), 200,
                    "Không tải được /duyetcongbo/duyetcongbo.js.");

            // Chặn gọi API khi chưa đăng nhập
            expectStatus(request("GET", root + "/hang-cho", null, null), 401,
                    "Hàng chờ duyệt vẫn cho phép truy cập không có token.");
            expectStatus(request("GET", root + "/thong-ke", null, null), 401,
                    "API thống kê vẫn cho phép truy cập không có token.");

            String pdt = login(base, "demo_pdt");
            String gv1 = login(base, "demo_gv");
            String gv2 = login(base, "demo_gv2");
            String truongKhoa = login(base, "demo_truongkhoa");
            String admin = login(base, "demo_admin");
            String sv01 = login(base, "demo01");
            String sv03 = login(base, "demo03");

            // ==================== TRA-01: HÀNG CHỜ DUYỆT, DUYỆT HOẶC TRẢ LẠI ====================
            JsonNode waitingQueue = body(request("GET", root + "/hang-cho?status=CHO_DUYET", pdt, null), 200);
            check(waitingQueue.size() == 1, "Hàng chờ CHO_DUYET ban đầu phải có đúng 1 bảng điểm (CS101-2026-01).");
            JsonNode sheet1Summary = waitingQueue.get(0);
            long sheet1Id = sheet1Summary.path("id").asLong();
            check("CS101-2026-01".equals(sheet1Summary.path("classCode").asText()), "Sai mã lớp ở bảng điểm chờ duyệt.");
            check(sheet1Summary.path("version").asInt() == 1, "Phiên bản khởi tạo phải là v1.");
            check(new BigDecimal("7.60").compareTo(new BigDecimal(sheet1Summary.path("averageScore").asText())) == 0,
                    "Điểm mẫu 8, 7, 6, 9 với trọng số 10/20/30/40 phải cho tổng 7.60.");

            // Phân quyền nghiêm ngặt: chỉ Phòng Đào tạo được duyệt / trả lại / công bố
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/duyet", gv1, "{}"), 403,
                    "Giảng viên không được phép duyệt bảng điểm.");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/duyet", truongKhoa, "{}"), 403,
                    "Trưởng khoa không được phép duyệt bảng điểm (chỉ Phòng Đào tạo).");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/duyet", admin, "{}"), 403,
                    "Admin không được phép duyệt bảng điểm (chỉ Phòng Đào tạo).");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/duyet", sv01, "{}"), 403,
                    "Sinh viên không được phép duyệt bảng điểm.");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/tra-lai", gv1, "{\"reason\":\"Thử\"}"), 403,
                    "Giảng viên không được phép trả lại bảng điểm.");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/cong-bo", gv1, "{}"), 403,
                    "Giảng viên không được phép công bố bảng điểm.");

            // Cách ly giảng viên: demo_gv không xem được bảng điểm lớp CS101-2026-02 (#2) của demo_gv2
            JsonNode gv1Sheets = body(request("GET", root + "/hang-cho", gv1, null), 200);
            check(gv1Sheets.size() == 1 && gv1Sheets.get(0).path("classId").asLong() == 1L,
                    "Giảng viên demo_gv chỉ được thấy bảng điểm lớp mình phụ trách.");
            expectStatus(request("GET", root + "/bang-diem/2", gv1, null), 400,
                    "Giảng viên demo_gv vẫn xem được bảng điểm lớp của giảng viên khác.");

            // Không được công bố bản đang CHO_DUYET (phải qua DA_DUYET trước)
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/cong-bo", pdt, "{}"), 400,
                    "Không được công bố bảng điểm chưa duyệt.");

            // TRA-01: Trả lại bắt buộc phải có lý do
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/tra-lai", pdt, "{}"), 400,
                    "Trả lại bảng điểm không nhập lý do vẫn được chấp nhận.");
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/tra-lai", pdt, "{\"reason\":\"   \"}"), 400,
                    "Trả lại bảng điểm với lý do rỗng vẫn được chấp nhận.");

            // Phòng Đào tạo trả lại bảng điểm #1 kèm lý do hợp lệ
            JsonNode returnedV1 = body(request("POST", root + "/bang-diem/" + sheet1Id + "/tra-lai", pdt,
                    "{\"reason\":\"Cần đối chiếu lại điểm chuyên cần buổi cuối\"}"), 200);
            check("TRA_LAI".equals(returnedV1.path("summary").path("status").asText()),
                    "Sau khi trả lại, trạng thái phải là TRA_LAI.");
            check(returnedV1.path("summary").path("returnReason").asText().contains("đối chiếu"),
                    "Thiếu lý do trả lại trong chi tiết bảng điểm.");
            check(returnedV1.path("history").size() == 2,
                    "Lịch sử bảng điểm v1 phải có 2 mốc (GUI_DUYET và TRA_LAI).");

            // Không được duyệt bản đã TRA_LAI (chỉ duyệt bản đang CHO_DUYET)
            expectStatus(request("POST", root + "/bang-diem/" + sheet1Id + "/duyet", pdt, "{}"), 400,
                    "Vẫn duyệt được bản đang ở trạng thái TRA_LAI.");

            // Kiểm tra ràng buộc gửi duyệt từ giảng viên (HAI-03 -> TRA-01)
            List<Map<String, Object>> validComponents = List.of(
                    Map.of("name", "Chuyên cần", "maxScore", 10, "weight", 10),
                    Map.of("name", "Bài tập", "maxScore", 10, "weight", 20),
                    Map.of("name", "Giữa kỳ", "maxScore", 10, "weight", 30),
                    Map.of("name", "Cuối kỳ", "maxScore", 10, "weight", 40));

            // 1. Giảng viên không phụ trách lớp #2 không được gửi duyệt cho lớp #2
            expectStatus(request("POST", root + "/bang-diem/gui-duyet", gv1,
                    JSON.writeValueAsString(buildSubmitPayload(2L, validComponents, 3L, List.of(8, 7, 6, 9), "Thử trái phép"))),
                    400, "Giảng viên demo_gv vẫn gửi duyệt được cho lớp #2 của demo_gv2.");

            // 2. Chặn tổng trọng số khác 100%
            List<Map<String, Object>> badWeights = List.of(
                    Map.of("name", "Chuyên cần", "maxScore", 10, "weight", 20),
                    Map.of("name", "Cuối kỳ", "maxScore", 10, "weight", 50));
            expectStatus(request("POST", root + "/bang-diem/gui-duyet", gv1,
                    JSON.writeValueAsString(buildSubmitPayload(1L, badWeights, 1L, List.of(8, 9), "Sai trọng số"))),
                    400, "Không chặn bảng điểm có tổng trọng số khác 100%.");

            // 3. Chặn ô điểm trống (null != 0)
            List<Object> missingScores = new ArrayList<>();
            missingScores.add(8);
            missingScores.add(null);
            missingScores.add(6);
            missingScores.add(9);
            expectStatus(request("POST", root + "/bang-diem/gui-duyet", gv1,
                    JSON.writeValueAsString(buildSubmitPayload(1L, validComponents, 1L, missingScores, "Thiếu điểm"))),
                    400, "Không chặn ô điểm trống khi gửi duyệt (ô trống không được tự đổi thành 0).");

            // 4. Chặn điểm ngoài thang
            expectStatus(request("POST", root + "/bang-diem/gui-duyet", gv1,
                    JSON.writeValueAsString(buildSubmitPayload(1L, validComponents, 1L, List.of(8, 12, 6, 9), "Vượt thang"))),
                    400, "Không chặn điểm vượt điểm tối đa.");

            // 5. Giảng viên demo_gv sửa và gửi lại bản v2 hợp lệ (giữ đúng công thức 8, 7, 6, 9 -> 7.60)
            JsonNode submittedV2 = body(request("POST", root + "/bang-diem/gui-duyet", gv1,
                    JSON.writeValueAsString(buildSubmitPayload(1L, validComponents, 1L, List.of(8, 7, 6, 9),
                            "Đã kiểm tra lại điểm chuyên cần và gửi duyệt v2"))), 200);
            long sheetV2Id = submittedV2.path("summary").path("id").asLong();
            check(sheetV2Id != sheet1Id, "Gửi lại phải tạo phiên bản mới thay vì ghi đè v1.");
            check(submittedV2.path("summary").path("version").asInt() == 2, "Phiên bản gửi lại phải là v2.");
            check("CHO_DUYET".equals(submittedV2.path("summary").path("status").asText()), "Bản v2 phải ở trạng thái CHO_DUYET.");
            check(new BigDecimal("7.60").compareTo(new BigDecimal(submittedV2.path("rows").get(0).path("totalScore").asText())) == 0,
                    "Tổng điểm v2 phải bằng 7.60.");

            // Xác nhận bản v1 cũ vẫn được giữ nguyên (bảo toàn phiên bản lịch sử)
            JsonNode v1AfterV2 = body(request("GET", root + "/bang-diem/" + sheet1Id, pdt, null), 200);
            check(v1AfterV2.path("summary").path("version").asInt() == 1
                    && "TRA_LAI".equals(v1AfterV2.path("summary").path("status").asText()),
                    "Bản v1 không được bảo toàn sau khi gửi v2.");

            // ==================== TRA-02: DUYỆT, CÔNG BỐ, LỊCH SỬ & BÀN GIAO CHO SINH VIÊN ====================
            // Trước khi công bố: sinh viên demo01 KHÔNG thấy bảng điểm CHO_DUYET / TRA_LAI của lớp #1
            JsonNode sv01BeforePublish = body(request("GET", root + "/sinh-vien/ket-qua", sv01, null), 200);
            check(sv01BeforePublish.isEmpty(), "Sinh viên demo01 không được thấy điểm khi chưa công bố.");

            // Phòng Đào tạo duyệt bản v2 -> DA_DUYET
            JsonNode approvedV2 = body(request("POST", root + "/bang-diem/" + sheetV2Id + "/duyet", pdt,
                    "{\"note\":\"Đã kiểm tra đầy đủ thành phần điểm v2\"}"), 200);
            check("DA_DUYET".equals(approvedV2.path("summary").path("status").asText()), "Sau khi duyệt phải là DA_DUYET.");
            check(!approvedV2.path("summary").path("approvedByName").asText().isBlank()
                    && !approvedV2.path("summary").path("approvedAt").isNull(),
                    "Phải ghi nhận người duyệt và thời điểm duyệt.");

            // Khi mới ở DA_DUYET (chưa công bố), sinh viên demo01 VẪN chưa thấy điểm
            JsonNode sv01WhileApproved = body(request("GET", root + "/sinh-vien/ket-qua", sv01, null), 200);
            check(sv01WhileApproved.isEmpty(), "Sinh viên không được thấy điểm ở trạng thái DA_DUYET trước khi công bố.");

            // Phòng Đào tạo công bố bản v2 -> DA_CONG_BO
            JsonNode publishedV2 = body(request("POST", root + "/bang-diem/" + sheetV2Id + "/cong-bo", pdt,
                    "{\"note\":\"Công bố chính thức bảng điểm lớp CS101-2026-01 v2\"}"), 200);
            check("DA_CONG_BO".equals(publishedV2.path("summary").path("status").asText()),
                    "Sau khi công bố phải là DA_CONG_BO.");
            check(publishedV2.path("summary").path("version").asInt() == 2, "Phải giữ đúng phiên bản v2 khi công bố.");
            check(!publishedV2.path("summary").path("publishedByName").asText().isBlank()
                    && !publishedV2.path("summary").path("publishedAt").isNull(),
                    "Phải ghi nhận người công bố và thời điểm công bố.");

            // Không được công bố lại bản đã DA_CONG_BO
            expectStatus(request("POST", root + "/bang-diem/" + sheetV2Id + "/cong-bo", pdt, "{}"), 400,
                    "Không được công bố lại bảng điểm đã ở trạng thái DA_CONG_BO.");

            // Kiểm tra lịch sử bảng điểm v2 & lịch sử toàn lớp #1
            JsonNode v2History = body(request("GET", root + "/bang-diem/" + sheetV2Id + "/lich-su", pdt, null), 200);
            check(v2History.size() == 3, "Lịch sử bản v2 phải có đủ 3 bước: GUI_LAI, DUYET, CONG_BO.");
            check("GUI_LAI".equals(v2History.get(0).path("action").asText())
                    && "DUYET".equals(v2History.get(1).path("action").asText())
                    && "CONG_BO".equals(v2History.get(2).path("action").asText()),
                    "Thứ tự lịch sử bản v2 không đúng (GUI_LAI -> DUYET -> CONG_BO).");
            for (JsonNode entry : v2History) {
                check(!entry.path("actorName").asText().isBlank() && !entry.path("timestamp").isNull(),
                        "Mỗi dòng lịch sử phải ghi rõ người thao tác và thời điểm.");
            }
            JsonNode class1History = body(request("GET", root + "/lop/1/lich-su", pdt, null), 200);
            check(class1History.size() == 5, "Lịch sử toàn lớp #1 phải gộp đủ 5 mốc của cả v1 (2) và v2 (3).");

            // Bàn giao dữ liệu công bố cho sinh viên (cách ly theo từng sinh viên)
            JsonNode sv01Published = body(request("GET", root + "/sinh-vien/ket-qua", sv01, null), 200);
            check(sv01Published.size() == 1, "Sau khi công bố, demo01 phải thấy đúng 1 kết quả học phần của mình.");
            JsonNode sv01Grade = sv01Published.get(0);
            check("CS101-2026-01".equals(sv01Grade.path("classCode").asText())
                    && sv01Grade.path("version").asInt() == 2
                    && new BigDecimal("7.60").compareTo(new BigDecimal(sv01Grade.path("totalScore").asText())) == 0
                    && sv01Grade.path("components").size() == 4
                    && sv01Grade.path("componentScores").size() == 4,
                    "Dữ liệu công bố trả về cho demo01 không khớp phiên bản v2 / điểm tổng 7.60.");

            JsonNode sv03Published = body(request("GET", root + "/sinh-vien/ket-qua", sv03, null), 200);
            check(sv03Published.size() == 1
                    && "CS101-2026-02".equals(sv03Published.get(0).path("classCode").asText())
                    && new BigDecimal("8.60").compareTo(new BigDecimal(sv03Published.get(0).path("totalScore").asText())) == 0,
                    "Sinh viên demo03 chỉ được thấy điểm chính thức 8.60 lớp CS101-2026-02 của riêng mình.");

            // API bàn giao danh sách bảng điểm đã công bố
            JsonNode allPublished = body(request("GET", root + "/cong-bo", pdt, null), 200);
            check(allPublished.size() == 2, "Phải có đúng 2 bảng điểm đã công bố (CS101-2026-01 v2 và CS101-2026-02 v1).");

            // ==================== TRA-03: THỐNG KÊ THEO LỚP, HỌC KỲ ====================
            // 1. Khi KHÔNG truyền passThreshold -> KHÔNG tính tỷ lệ đạt (passedCount/failedCount/passRate = null)
            JsonNode statsNoThreshold = body(request("GET", root + "/thong-ke", pdt, null), 200);
            check(statsNoThreshold.path("passThreshold").isNull(),
                    "Khi không truyền ngưỡng đạt, passThreshold phải là null.");
            check(statsNoThreshold.path("semesters").size() >= 1 && statsNoThreshold.path("classes").size() >= 2,
                    "Thống kê phải trả về dữ liệu theo học kỳ và lớp học phần.");
            for (JsonNode cls : statsNoThreshold.path("classes")) {
                check(cls.path("passedCount").isNull() && cls.path("failedCount").isNull() && cls.path("passRate").isNull(),
                        "TRA-03: Không được tính số đạt/không đạt/tỷ lệ đạt khi chưa có ngưỡng đạt.");
                check(cls.path("gradedCount").asInt() + cls.path("ungradedCount").asInt() == cls.path("totalStudents").asInt(),
                        "Số SV có kết quả + chưa có kết quả phải bằng đúng sĩ số lớp.");
            }
            for (JsonNode sem : statsNoThreshold.path("semesters")) {
                check(sem.path("passedCount").isNull() && sem.path("failedCount").isNull() && sem.path("passRate").isNull(),
                        "TRA-03: Thống kê học kỳ không được tính tỷ lệ đạt khi chưa có ngưỡng.");
            }

            // 2. Tích hợp trực tiếp CUO-03: thêm SV20250002 vào lớp #1 qua API của Cường -> thống kê phải cập nhật ngay
            body(request("POST", base + "/api/lop-hoc-phan/1/sinh-vien", pdt, "[\"SV20250002\"]"), 200);
            JsonNode statsClass1AfterEnroll = body(request("GET", root + "/thong-ke?classId=1", pdt, null), 200);
            check(statsClass1AfterEnroll.path("classes").size() == 1, "Lọc classId=1 phải trả về đúng 1 lớp.");
            JsonNode c1 = statsClass1AfterEnroll.path("classes").get(0);
            check(c1.path("totalStudents").asInt() == 2,
                    "TRA-03: Sĩ số lớp #1 phải khớp danh sách lớp CUO-03 (= 2 sau khi thêm SV20250002).");
            check(c1.path("gradedCount").asInt() == 1 && c1.path("ungradedCount").asInt() == 1,
                    "TRA-03: Lớp #1 phải có 1 SV có kết quả công bố và 1 SV chưa có kết quả.");
            check(c1.path("passedCount").isNull() && c1.path("passRate").isNull(),
                    "TRA-03: Không có ngưỡng thì passRate vẫn phải là null.");

            // 3. Khi CÓ truyền passThreshold=5.0 -> 1 SV đạt (7.60 >= 5.0), tỷ lệ đạt 100.00%
            JsonNode statsPass5 = body(request("GET", root + "/thong-ke?classId=1&passThreshold=5.0", pdt, null), 200);
            JsonNode c1Pass5 = statsPass5.path("classes").get(0);
            check(c1Pass5.path("passedCount").asInt() == 1 && c1Pass5.path("failedCount").asInt() == 0
                    && new BigDecimal("100.00").compareTo(new BigDecimal(c1Pass5.path("passRate").asText())) == 0,
                    "Ngưỡng 5.0 với điểm 7.60 phải cho 1 đạt, 0 chưa đạt, tỷ lệ 100.00%.");

            // 4. Khi truyền passThreshold=8.0 -> 0 SV đạt (7.60 < 8.0), 1 chưa đạt, tỷ lệ 0.00%
            JsonNode statsPass8 = body(request("GET", root + "/thong-ke?classId=1&passThreshold=8.0", pdt, null), 200);
            JsonNode c1Pass8 = statsPass8.path("classes").get(0);
            check(c1Pass8.path("passedCount").asInt() == 0 && c1Pass8.path("failedCount").asInt() == 1
                    && new BigDecimal("0.00").compareTo(new BigDecimal(c1Pass8.path("passRate").asText())) == 0,
                    "Ngưỡng 8.0 với điểm 7.60 phải cho 0 đạt, 1 chưa đạt, tỷ lệ 0.00%.");

            // 5. Giảng viên demo_gv2 xem thống kê chỉ thấy lớp của mình (#2)
            JsonNode gv2Stats = body(request("GET", root + "/thong-ke?passThreshold=8.0", gv2, null), 200);
            check(gv2Stats.path("classes").size() == 1
                    && gv2Stats.path("classes").get(0).path("classId").asLong() == 2L
                    && gv2Stats.path("classes").get(0).path("passedCount").asInt() == 1,
                    "Giảng viên demo_gv2 chỉ được thấy thống kê lớp #2 của mình (điểm 8.60 đạt ngưỡng 8.0).");

            // 6. Chặn ngưỡng đạt ngoài khoảng [0, 10]
            expectStatus(request("GET", root + "/thong-ke?passThreshold=11", pdt, null), 400,
                    "Không chặn ngưỡng đạt > 10.");
            expectStatus(request("GET", root + "/thong-ke?passThreshold=-1", pdt, null), 400,
                    "Không chặn ngưỡng đạt < 0.");

            System.out.println("DUYET_CONG_BO_API_SMOKE_OK");
        }
    }

    private static Map<String, Object> buildSubmitPayload(long classId, List<Map<String, Object>> components,
                                                          long studentId, List<?> scores, String note) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("studentId", studentId);
        row.put("scores", scores);
        row.put("comment", "Nhận xét kiểm thử");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("classId", classId);
        payload.put("components", components);
        payload.put("rows", List.of(row));
        payload.put("note", note);
        return payload;
    }

    private static String login(String base, String username) throws Exception {
        JsonNode session = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", username, "password", "Demo@12345"))), 200);
        return session.path("token").asText();
    }

    private static HttpResponse<String> request(String method, String url, String token, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
        if (token != null) builder.header("Authorization", "Bearer " + token);
        if (json != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(json));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode body(HttpResponse<String> response, int expectedStatus) throws Exception {
        expectStatus(response, expectedStatus, "HTTP " + response.statusCode() + ": " + response.body());
        return JSON.readTree(response.body());
    }

    private static void expectStatus(HttpResponse<String> response, int expectedStatus, String message) {
        if (response.statusCode() != expectedStatus) {
            throw new AssertionError(message + " (expected " + expectedStatus + ", got " + response.statusCode()
                    + ", body=" + response.body() + ")");
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
