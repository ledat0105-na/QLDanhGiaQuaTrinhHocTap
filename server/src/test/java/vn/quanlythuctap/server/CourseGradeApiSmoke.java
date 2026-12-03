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

/** End-to-end smoke for HAI-01..03, TRA-01..03 and DAT-03 course grades. */
public final class CourseGradeApiSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    public static void main(String[] args) throws Exception {
        int registry = freePort();
        int service = freePort();
        while (service == registry) service = freePort();
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(ThucTapApplication.class)
                .run("--server.port=0", "--internship.mode=demo", "--internship.registry-port=" + registry,
                        "--internship.service-port=" + service)) {
            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            String base = "http://127.0.0.1:" + port;
            String teacher = login(base, "demo_gv");
            String pdt = login(base, "demo_pdt");
            String student1 = login(base, "demo01");
            String student2 = login(base, "demo02");
            String student4 = login(base, "demo04");
            JsonNode classes = body(request("GET", base + "/api/lop-hoc-phan", teacher, null), 200);
            long classId = classes.get(0).path("id").asLong();
            body(request("POST", base + "/api/lop-hoc-phan/" + classId + "/sinh-vien", pdt,
                    "[\"SV20250002\"]"), 200);
            body(request("POST", base + "/api/lop-hoc-phan/" + classId + "/sinh-vien", pdt,
                    "[\"SV20250004\"]"), 200);
            JsonNode initial = body(request("GET", base + "/api/lop-hoc-phan/" + classId + "/bang-diem", teacher, null), 200);
            check(initial.path("rows").size() == 3 && row(initial.path("rows"), 1) != null,
                    "Teacher did not see the assigned course roster.");
            expectStatus(request("GET", base + "/api/lop-hoc-phan/" + classId + "/bang-diem", student1, null), 403,
                    "Student could read a teacher grade sheet.");

            String components = "{\"revision\":0,\"components\":["
                    + "{\"name\":\"Chuyen can\",\"maximum\":10,\"weight\":10},"
                    + "{\"name\":\"Bai tap\",\"maximum\":10,\"weight\":20},"
                    + "{\"name\":\"Giua ky\",\"maximum\":10,\"weight\":30},"
                    + "{\"name\":\"Cuoi ky\",\"maximum\":10,\"weight\":40}]}";
            JsonNode configured = body(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/thanh-phan", teacher, components), 200);
            long revision = configured.path("revision").asLong();
            String incomplete = "{\"revision\":" + revision + ",\"rows\":["
                    + "{\"studentId\":1,\"scores\":[8,7,null,9],\"comments\":\"Tot\"},"
                    + "{\"studentId\":2,\"scores\":[0,0,0,0],\"comments\":\"Diem 0 hop le\"},"
                    + "{\"studentId\":4,\"scores\":[null,null,null,null],\"attendanceStatus\":\"VANG_CO_PHEP\",\"absenceReason\":\"Nghi om co giay\",\"comments\":\"\"}]}";
            JsonNode draft = body(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem", teacher, incomplete), 200);
            expectStatus(request("POST", base + "/api/lop-hoc-phan/" + classId + "/bang-diem/gui-duyet",
                    teacher, "{\"revision\":" + draft.path("revision").asLong() + "}"), 400,
                    "Blank component was accepted as a zero score.");

            expectStatus(request("PUT", base + "/api/lop-hoc-phan/" + classId + "/bang-diem/thanh-phan",
                    teacher, components), 400, "A stale revision was accepted.");
            String complete = "{\"revision\":" + draft.path("revision").asLong() + ",\"rows\":["
                    + "{\"studentId\":1,\"scores\":[8,7,6,9],\"comments\":\"Dat\"},"
                    + "{\"studentId\":2,\"scores\":[0,0,0,0],\"comments\":\"Diem 0 hop le\"},"
                    + "{\"studentId\":4,\"scores\":[null,null,null,null],\"attendanceStatus\":\"VANG_CO_PHEP\",\"absenceReason\":\"Nghi om co giay\",\"comments\":\"\"}]}";
            JsonNode saved = body(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem", teacher, complete), 200);
            check(row(saved.path("rows"), 1).path("total").decimalValue()
                            .compareTo(new java.math.BigDecimal("7.60")) == 0,
                    "Weighted example 8/7/6/9 at 10/20/30/40 did not produce 7.60: "
                            + row(saved.path("rows"), 1).path("total"));
            check(row(saved.path("rows"), 2).path("total").decimalValue().signum() == 0,
                    "A real zero score was treated as missing.");
            check(row(saved.path("rows"), 4).path("total").isNull()
                            && row(saved.path("rows"), 4).path("attendanceStatus").asText().equals("VANG_CO_PHEP"),
                    "Excused absence was confused with zero or an unentered grade.");
            String invalidWeights = "{\"revision\":" + saved.path("revision").asLong() + ",\"components\":["
                    + "{\"name\":\"Chuyen can\",\"maximum\":10,\"weight\":15},"
                    + "{\"name\":\"Bai tap\",\"maximum\":10,\"weight\":15},"
                    + "{\"name\":\"Giua ky\",\"maximum\":10,\"weight\":30},"
                    + "{\"name\":\"Cuoi ky\",\"maximum\":10,\"weight\":30}]}";
            expectStatus(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/thanh-phan", teacher, invalidWeights), 400,
                    "A component configuration whose weights did not total 100% was accepted.");
            String lowerMaximumRequest = "{\"revision\":" + saved.path("revision").asLong() + ",\"components\":["
                    + "{\"name\":\"Chuyen can\",\"maximum\":7,\"weight\":10},"
                    + "{\"name\":\"Bai tap\",\"maximum\":10,\"weight\":20},"
                    + "{\"name\":\"Giua ky\",\"maximum\":10,\"weight\":30},"
                    + "{\"name\":\"Cuoi ky\",\"maximum\":10,\"weight\":40}]}";
            expectStatus(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/thanh-phan", teacher, lowerMaximumRequest), 400,
                    "Lowering the maximum below an existing score silently discarded or accepted it.");
            String reweight = "{\"revision\":" + saved.path("revision").asLong() + ",\"components\":["
                    + "{\"name\":\"Chuyen can\",\"maximum\":10,\"weight\":15},"
                    + "{\"name\":\"Bai tap\",\"maximum\":10,\"weight\":15},"
                    + "{\"name\":\"Giua ky\",\"maximum\":10,\"weight\":30},"
                    + "{\"name\":\"Cuoi ky\",\"maximum\":10,\"weight\":40}]}";
            JsonNode reweighted = body(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/thanh-phan", teacher, reweight), 200);
            check(row(reweighted.path("rows"), 1).path("scores").get(0).decimalValue()
                            .compareTo(new java.math.BigDecimal("8")) == 0
                            && row(reweighted.path("rows"), 1).path("total").decimalValue()
                            .compareTo(new java.math.BigDecimal("7.65")) == 0,
                    "Changing weights discarded saved component scores or calculated the weighted result incorrectly.");
            String restoreWeights = "{\"revision\":" + reweighted.path("revision").asLong() + ",\"components\":["
                    + "{\"name\":\"Chuyen can\",\"maximum\":10,\"weight\":10},"
                    + "{\"name\":\"Bai tap\",\"maximum\":10,\"weight\":20},"
                    + "{\"name\":\"Giua ky\",\"maximum\":10,\"weight\":30},"
                    + "{\"name\":\"Cuoi ky\",\"maximum\":10,\"weight\":40}]}";
            saved = body(request("PUT", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/thanh-phan", teacher, restoreWeights), 200);
            check(row(saved.path("rows"), 1).path("scores").get(0).decimalValue()
                            .compareTo(new java.math.BigDecimal("8")) == 0
                            && row(saved.path("rows"), 1).path("total").decimalValue()
                            .compareTo(new java.math.BigDecimal("7.60")) == 0,
                    "Restoring the v1 weights did not preserve component scores.");
            expectStatus(request("POST", base + "/api/bang-diem/" + classId + "/cong-bo", pdt,
                    "{\"revision\":" + saved.path("revision").asLong() + "}"), 400,
                    "Unapproved grade sheet was published.");
            JsonNode submitted = body(request("POST", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/gui-duyet", teacher, "{\"revision\":" + saved.path("revision").asLong() + "}"), 200);
            check(submitted.path("status").asText().equals("CHO_DUYET"), "Submission did not enter review queue.");
            expectStatus(request("GET", base + "/api/bang-diem/cho-duyet", teacher, null), 403,
                    "Teacher could access the PDT review queue.");
            String clerk = login(base, "demo_giaovu");
            String decision = "{\"revision\":" + submitted.path("revision").asLong() + ",\"approve\":true,\"reason\":\"\"}";
            expectStatus(request("POST", base + "/api/bang-diem/" + classId + "/quyet-dinh", clerk, decision), 403,
                    "Faculty clerk could approve a course-grade sheet.");
            expectStatus(request("POST", base + "/api/bang-diem/" + classId + "/cong-bo", clerk,
                    "{\"revision\":" + submitted.path("revision").asLong() + "}"), 403,
                    "Faculty clerk could publish a course-grade sheet.");
            JsonNode approved = body(request("POST", base + "/api/bang-diem/" + classId + "/quyet-dinh", pdt,
                    "{\"revision\":" + submitted.path("revision").asLong() + ",\"approve\":true,\"reason\":\"\"}"), 200);
            JsonNode published = body(request("POST", base + "/api/bang-diem/" + classId + "/cong-bo", pdt,
                    "{\"revision\":" + approved.path("revision").asLong() + "}"), 200);
            check(published.path("status").asText().equals("DA_CONG_BO"), "Approved sheet did not publish.");

            JsonNode result1 = body(request("GET", base + "/api/me/ket-qua", student1, null), 200);
            check(hasScore(result1, "CS101", "7.60"), "Student did not see their own published score.");
            JsonNode result2 = body(request("GET", base + "/api/me/ket-qua", student2, null), 200);
            check(hasScore(result2, "CS101", "0.00"), "Published score 0 was missing or confused with no grade.");
            JsonNode result4 = body(request("GET", base + "/api/me/ket-qua", student4, null), 200);
            check(hasExcusedAbsence(result4, "CS101", "Nghi om co giay"),
                    "The published excused absence was not returned distinctly.");
            check(hasComponent(result1, "CS101", "Chuyen can", "8.00"), "Published component scores were not returned to the student.");
            JsonNode stats = body(request("GET", base + "/api/bang-diem/" + classId + "/thong-ke?nguongDat=5",
                    pdt, null), 200);
            check(stats.path("totalStudents").asInt() == 3 && stats.path("withGrade").asInt() == 2
                    && stats.path("withoutGrade").asInt() == 0 && stats.path("excusedAbsent").asInt() == 1
                    && stats.path("passed").asInt() == 1
                    && stats.path("passRate").decimalValue().compareTo(new java.math.BigDecimal("50.00")) == 0,
                    "Grade statistics did not match the course roster.");
            JsonNode semesters = body(request("GET", base + "/api/hoc-ky", pdt, null), 200);
            check(!semesters.isEmpty(), "No semester was available for aggregate statistics.");
            long semesterId = classes.get(0).path("semester").path("id").asLong();
            JsonNode semesterStats = body(request("GET", base + "/api/bang-diem/thong-ke-hoc-ky?semesterId="
                    + semesterId + "&nguongDat=5", pdt, null), 200);
            boolean includesClass = false;
            for (JsonNode courseStats : semesterStats.path("classes"))
                if (courseStats.path("classId").asLong() == classId) includesClass = true;
            check(includesClass && semesterStats.path("totalStudents").asInt() >= stats.path("totalStudents").asInt()
                            && semesterStats.path("withGrade").asInt() >= stats.path("withGrade").asInt(),
                    "Semester statistics did not aggregate the selected course and its roster.");
            expectStatus(request("GET", base + "/api/bang-diem/thong-ke-hoc-ky?semesterId=" + semesterId,
                    clerk, null), 403, "Faculty clerk could access Phòng Đào tạo grade statistics.");

            JsonNode adjustment = body(request("POST", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/dieu-chinh", teacher, "{\"revision\":" + published.path("revision").asLong()
                    + ",\"reason\":\"Sai diem giua ky\"}"), 200);
            check(adjustment.path("status").asText().equals("DIEU_CHINH_NHAP")
                            && adjustment.path("publishedSnapshot").path("revision").asLong() == published.path("revision").asLong(),
                    "Adjustment draft did not retain the currently published snapshot.");
            check(hasScore(body(request("GET", base + "/api/me/ket-qua", student1, null), 200), "CS101", "7.60"),
                    "Starting an adjustment changed the currently published student result.");
            String corrected = "{\"revision\":" + adjustment.path("revision").asLong() + ",\"rows\":["
                    + "{\"studentId\":1,\"scores\":[8,7,8,9],\"comments\":\"Da dieu chinh\"},"
                    + "{\"studentId\":2,\"scores\":[0,0,0,0],\"comments\":\"Diem 0 hop le\"},"
                    + "{\"studentId\":4,\"scores\":[null,null,null,null],\"attendanceStatus\":\"VANG_CO_PHEP\",\"absenceReason\":\"Nghi om co giay\",\"comments\":\"\"}]}";
            JsonNode correctedDraft = body(request("PUT", base + "/api/lop-hoc-phan/" + classId + "/bang-diem",
                    teacher, corrected), 200);
            JsonNode correctionSent = body(request("POST", base + "/api/lop-hoc-phan/" + classId
                    + "/bang-diem/gui-duyet", teacher, "{\"revision\":" + correctedDraft.path("revision").asLong() + "}"), 200);
            check(correctionSent.path("status").asText().equals("CHO_DUYET_DIEU_CHINH"),
                    "Adjustment was sent through the ordinary review state.");
            JsonNode correctionApproved = body(request("POST", base + "/api/bang-diem/" + classId + "/quyet-dinh", pdt,
                    "{\"revision\":" + correctionSent.path("revision").asLong() + ",\"approve\":true,\"reason\":\"\"}"), 200);
            check(correctionApproved.path("status").asText().equals("DA_DUYET_DIEU_CHINH"),
                    "Adjustment approval state was not retained.");
            check(hasScore(body(request("GET", base + "/api/me/ket-qua", student1, null), 200), "CS101", "7.60"),
                    "Approval replaced the old published version before the new version was published.");
            JsonNode correctedPublished = body(request("POST", base + "/api/bang-diem/" + classId + "/cong-bo", pdt,
                    "{\"revision\":" + correctionApproved.path("revision").asLong() + "}"), 200);
            check(correctedPublished.path("status").asText().equals("DA_CONG_BO")
                            && hasScore(body(request("GET", base + "/api/me/ket-qua", student1, null), 200), "CS101", "8.20"),
                    "The corrected version was not published after approval.");
            check(body(request("GET", base + "/api/bang-diem/" + classId + "/lich-su", pdt, null), 200).size() >= 5,
                    "Grade history did not retain the lifecycle and adjustment actions.");
            System.out.println("PASS: grading lifecycle, blank/zero/excused absence, component results, RBAC, statistics and versioned adjustment.");
        }
    }

    private static boolean hasScore(JsonNode rows, String courseCode, String expected) {
        for (JsonNode row : rows) if (row.path("classCode").asText().startsWith(courseCode)
                && !row.path("score").isNull()
                && row.path("score").decimalValue().setScale(2).toPlainString().equals(expected)) return true;
        return false;
    }

    private static boolean hasExcusedAbsence(JsonNode rows, String courseCode, String reason) {
        for (JsonNode row : rows) if (row.path("classCode").asText().startsWith(courseCode)
                && row.path("attendanceStatus").asText().equals("VANG_CO_PHEP")
                && row.path("absenceReason").asText().equals(reason) && row.path("score").isNull()) return true;
        return false;
    }

    private static boolean hasComponent(JsonNode rows, String courseCode, String componentName, String expected) {
        for (JsonNode row : rows) if (row.path("classCode").asText().startsWith(courseCode))
            for (JsonNode component : row.path("components"))
                if (component.path("name").asText().equals(componentName)
                        && component.path("score").decimalValue().setScale(2).toPlainString().equals(expected)) return true;
        return false;
    }

    private static JsonNode row(JsonNode rows, long studentId) {
        for (JsonNode row : rows) if (row.path("studentId").asLong() == studentId) return row;
        return null;
    }

    private static String login(String base, String user) throws Exception {
        JsonNode result = body(request("POST", base + "/api/auth/login", null,
                JSON.writeValueAsString(Map.of("username", user, "password", "Demo@12345"))), 200);
        return "Bearer " + result.path("token").asText();
    }

    private static HttpResponse<String> request(String method, String url, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url));
        if (token != null) builder.header("Authorization", token);
        if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode body(HttpResponse<String> response, int expected) throws Exception {
        expectStatus(response, expected, "Unexpected HTTP status: " + response.body());
        return response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body());
    }

    private static void expectStatus(HttpResponse<String> response, int expected, String message) {
        check(response.statusCode() == expected, message + " Expected " + expected + ", got " + response.statusCode()
                + ": " + response.body());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }
}
