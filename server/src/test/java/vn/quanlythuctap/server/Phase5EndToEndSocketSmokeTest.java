package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedEvidenceClient;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoClassRosterStore;
import vn.quanlythuctap.server.model.DemoCourseClassStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeRepository;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.UnifiedSocketServer;
import vn.quanlythuctap.server.theodoi.TrackingConfig;

import javax.net.ServerSocketFactory;
import javax.net.SocketFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end automated smoke test for Phase 5 + final recognition over real TCP UnifiedSocketServer (port 9443 protocol)
 * backed by DemoStore + DemoTrackingDao. Mirrors docs/DEMO_SCRIPT_PHASE5.md step by step.
 */
class Phase5EndToEndSocketSmokeTest {

    private static Session login(UnifiedSocketClient client, String username) throws Exception {
        JsonNode payload = client.send("LOGIN", "", Map.of("username", username, "password", "Demo@12345")).payload();
        return ProtocolEnvelope.mapper().treeToValue(payload, Session.class);
    }

    @Test
    void fullPhase5ChainOverUnifiedSocketOnDemoStore() throws Exception {
        Path tempDir = Files.createTempDirectory("phase5-e2e-");
        DemoAcademicCatalogStore catalog = new DemoAcademicCatalogStore();
        DemoStore store = new DemoStore(catalog);
        DemoCourseClassStore classes = new DemoCourseClassStore(catalog, store);
        DemoClassRosterStore roster = new DemoClassRosterStore(classes, store);
        var tracking = TrackingConfig.create("demo", store, null, null, null);
        var process = new WorkflowProcessService(store, store.documents(), tracking);
        var extensions = new WorkflowExtensions(store, process);
        var evidence = new WorkflowEvidence(store, process);
        var docs = new DocumentService(store, store.documents());
        var grades = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        var monitoring = new MonitoringEngine(tempDir.resolve("mon.log"));
        var sessions = new ClientSessionManager();
        var dispatcher = new RequestDispatcher(
                new InternshipController(store), docs, grades, sessions, monitoring, new LoginRateLimiter(200, 60_000, 60_000))
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(store, process, extensions, evidence, tracking);

        try (var server = new UnifiedSocketServer("127.0.0.1", 0, 50, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sessions, dispatcher, monitoring);
             var client = new UnifiedSocketClient("127.0.0.1", server.port())) {
            client.connect();

            Session clerk = login(client, "demo_giaovu");
            Session deputyHead = login(client, "demo_phokhoa");
            Session head = login(client, "demo_truongkhoa");
            Session pdt = login(client, "demo_pdt");
            Session deputyPdt = login(client, "demo_phophongpdt");
            Session ctsv = login(client, "demo_ctsv");
            Session deputyCtsv = login(client, "demo_phophongctsv");
            Session office = login(client, "demo_hanhchinh");
            Session gv = login(client, "demo_gv");
            Session unitRep = login(client, "demo_donvi");
            Session manager = login(client, "demo_quanlytt");
            Session instructor = login(client, "demo_huongdan");
            Session student = login(client, "demo01");

            // Step 0: Create & open round, set eligibility, student submits dossier -> CHO_DUYET
            long facultyId = client.send("DEPARTMENTS", clerk.token(), Map.of()).payload().get(0).path("id").asLong();
            long orgId = client.send("ORGANISATIONS", student.token(), Map.of()).payload().get(0).path("id").asLong();
            LocalDate today = LocalDate.now();
            long roundId = client.send("CREATE_PLAN_ROUND", clerk.token(), Map.of(
                    "departmentId", facultyId, "name", "Đợt E2E Phase 5", "semester", "HK1", "schoolYear", "2026-2027",
                    "startDate", today.toString(), "endDate", today.plusMonths(3).toString(),
                    "opensAt", LocalDateTime.now().minusHours(1).withSecond(0).withNano(0).toString(),
                    "closesAt", LocalDateTime.now().plusDays(15).withSecond(0).withNano(0).toString(),
                    "reportAt", today.plusMonths(3).atTime(9, 0).toString(), "proposal", "Kế hoạch demo Phase 5"
            )).payload().path("id").asLong();
            client.send("WF_PLAN_STEP", deputyHead.token(), Map.of("roundId", roundId, "command", Map.of(
                    "action", "THAM_DINH_KE_HOACH", "note", "Rà soát đạt", "evidence", "Kế hoạch")));
            client.send("CHANGE_PLAN_ROUND_STATUS", clerk.token(), Map.of("roundId", roundId, "status", "CHO_PHE_DUYET"));
            client.send("CHANGE_PLAN_ROUND_STATUS", head.token(), Map.of("roundId", roundId, "status", "DA_PHE_DUYET"));
            client.send("CHANGE_PLAN_ROUND_STATUS", clerk.token(), Map.of("roundId", roundId, "status", "MO_DANG_KY"));
            long studentId = store.listStudents(facultyId).stream()
                    .filter(s -> s.accountId() == student.accountId()).findFirst().orElseThrow().studentId();
            client.send("SAVE_ELIGIBILITY", pdt.token(), Map.of("roundId", roundId, "draft", Map.of(
                    "studentId", studentId, "eligible", true, "reason", "Đủ điều kiện",
                    "criteria", List.of(Map.of("name", "Tín chỉ", "threshold", ">=90", "comparedValue", "105",
                            "evidence", "Bảng điểm", "passed", true)))));
            client.send("SUBMIT_DOSSIER", student.token(), Map.of(
                    "roundId", roundId, "organisationId", orgId, "position", "Java Engineer Intern", "description", "Thực tập hệ thống Socket"));
            long dossierId = store.listWorkflowDossiers(student.accountId()).stream()
                    .filter(d -> d.roundId() == roundId).findFirst().orElseThrow().id();
            assertThat(statusOf(store, student.accountId(), dossierId)).isEqualTo("CHO_DUYET");

            // Step 1: Assign GVHD via socket
            assertThat(client.send("WF_ADVISORS", clerk.token(), Map.of()).payload().size()).isGreaterThanOrEqualTo(1);
            client.send("WF_DOSSIER_ASSIGN_ADVISOR", clerk.token(), Map.of("dossierId", dossierId, "advisorAccountId", gv.accountId()));

            // Step 2: Clerk round 1 -> 4-party verify -> Clerk round 2 -> Faculty review -> Head approve -> CHO_TIEP_NHAN
            Path evFile = tempDir.resolve("minh-chung.txt");
            Files.writeString(evFile, "Minh chứng kiểm tra hồ sơ Phase 5", StandardCharsets.UTF_8);
            String evAsset = "asset:" + UnifiedEvidenceClient.uploadFile(client, pdt.token(), "ho-so", dossierId, evFile, "HOC_VU").path("id").asText();
            client.send("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                    "action", "KIEM_TRA_VONG_1", "note", "Đủ hồ sơ vòng 1", "evidence", evAsset,
                    "checklist", List.of("DON_DANG_KY", "MINH_CHUNG"))));
            store.verifyDossier(pdt.accountId(), dossierId, "DAO_TAO", new vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft(true, "Đạt", evAsset));
            store.verifyDossier(deputyPdt.accountId(), dossierId, "DAO_TAO", new vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft(true, "Duyệt", evAsset));
            store.verifyDossier(ctsv.accountId(), dossierId, "CTSV", new vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft(true, "Đạt", evAsset));
            store.verifyDossier(deputyCtsv.accountId(), dossierId, "CTSV", new vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft(true, "Duyệt", evAsset));
            client.send("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                    "action", "KIEM_TRA_VONG_2", "note", "Đủ checklist đơn vị", "evidence", evAsset,
                    "checklist", List.of("DON_VI", "VI_TRI", "MO_TA", "THOI_GIAN", "NGUOI_HUONG_DAN", "DIEU_KIEN"))));
            client.send("WF_DOSSIER_FACULTY_REVIEW", deputyHead.token(), Map.of("dossierId", dossierId, "comment", "Phù hợp chuyên môn"));
            client.send("DECIDE_DOSSIER", head.token(), Map.of("dossierId", dossierId, "approve", true, "reason", "Cho đi thực tập"));
            assertThat(statusOf(store, student.accountId(), dossierId)).isEqualTo("CHO_TIEP_NHAN");

            // Step 3: Introduction letter issued over socket 9443
            int letterRev = client.send("DOC_CREATE", clerk.token(), Map.of("dossierId", dossierId, "draft", Map.of(
                    "type", "GIAY_GIOI_THIEU", "title", "Giấy giới thiệu", "objectives", "",
                    "content", "Giới thiệu sinh viên", "expectedResults", "", "recipient", "Đơn vị thực tập"))).payload().path("revision").asInt();
            client.send("DOC_SUBMIT", clerk.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", letterRev, "detail", ""));
            client.send("DOC_SIGN", head.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", letterRev, "detail", ""));
            client.send("DOC_CHECK_ADMIN", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", letterRev,
                    "detail", "THAM_QUYEN,THE_THUC,SO_VAN_BAN,PHU_LUC,DANH_SACH,HIEU_LUC"));
            client.send("DOC_STAMP", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", letterRev, "detail", ""));
            client.send("DOC_ISSUE", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", letterRev, "detail", ""));

            // Step 4: Intake -> DA_TIEP_NHAN
            client.send("WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", dossierId));
            assertThat(statusOf(store, student.accountId(), dossierId)).isEqualTo("DA_TIEP_NHAN");

            // Step 5: Host unit accepts & assigns manager + instructor -> DANG_THUC_TAP
            assertThat(client.send("WF_UNIT_CONTACTS", unitRep.token(), Map.of("dossierId", dossierId)).payload().size()).isGreaterThanOrEqualTo(2);
            client.send("WF_DOSSIER_UNIT_DECISION", unitRep.token(), Map.of(
                    "dossierId", dossierId, "accepted", true, "reason", "Tiếp nhận sinh viên",
                    "managerAccountId", manager.accountId(), "instructorAccountId", instructor.accountId(),
                    "startDate", today.toString(), "endDate", today.plusMonths(2).toString(),
                    "location", "Phòng R&D Tầng 5", "rules", "Tuân thủ giờ làm việc và nội quy an toàn"));
            assertThat(statusOf(store, student.accountId(), dossierId)).isEqualTo("DANG_THUC_TAP");

            // Step 6: Outline 3-party signature over socket 9443
            int outlineRev = client.send("DOC_CREATE", student.token(), Map.of("dossierId", dossierId, "draft", Map.of(
                    "type", "DE_CUONG", "title", "Đề cương thực tập", "objectives", "Nắm vững quy trình",
                    "content", "Xây dựng và kiểm thử", "expectedResults", "Sản phẩm chạy ổn định", "recipient", ""))).payload().path("revision").asInt();
            client.send("DOC_SUBMIT", student.token(), Map.of("dossierId", dossierId, "type", "DE_CUONG", "revision", outlineRev, "detail", ""));
            for (Session signer : List.of(student, ctsv, instructor)) {
                client.send("DOC_SIGN", signer.token(), Map.of("dossierId", dossierId, "type", "DE_CUONG", "revision", outlineRev, "detail", ""));
            }

            // Step 7: Rubric criteria (sum = 100%)
            JsonNode criteria = client.send("TRACKING_CRITERIA_SAVE", clerk.token(), Map.of("roundId", roundId, "criteria", List.of(
                    Map.of("name", "Thái độ", "maxScore", 10, "weight", 10, "order", 1),
                    Map.of("name", "Kỹ năng", "maxScore", 10, "weight", 20, "order", 2),
                    Map.of("name", "Chuyên môn", "maxScore", 10, "weight", 30, "order", 3),
                    Map.of("name", "Sản phẩm", "maxScore", 10, "weight", 40, "order", 4)))).payload();
            assertThat(criteria.size()).isEqualTo(4);

            // Step 8: Create schedule
            long scheduleId = client.send("TRACKING_SCHEDULE_CREATE", manager.token(), Map.of(
                    "dossierId", dossierId, "startDate", today.toString(), "endDate", today.plusDays(14).toString(),
                    "task", "Phát triển tính năng thực tập", "expectedDeliverable", "Bản demo + test", "status", "DANG_THUC_HIEN"))
                    .payload().path("id").asLong();

            // Step 9 & 10: Student log with uploaded evidence + instructor confirms CO_MAT
            String logEv = "asset:" + UnifiedEvidenceClient.uploadFile(client, student.token(), "ho-so", dossierId, evFile, "SAN_PHAM").path("id").asText();
            long logId = client.send("TRACKING_LOG_CREATE", student.token(), Map.of(
                    "dossierId", dossierId, "scheduleId", scheduleId, "date", today.toString(),
                    "content", "Triển khai socket + Swing", "result", "Đạt yêu cầu", "evidence", logEv)).payload().path("id").asLong();
            JsonNode confirmed = client.send("TRACKING_LOG_CONFIRM", instructor.token(), Map.of(
                    "logId", logId, "attendanceStatus", "CO_MAT", "comment", "Đúng tiến độ")).payload();
            assertThat(confirmed.path("attendanceStatus").asText()).isEqualTo("CO_MAT");

            // Step 11 & 12: Comment sheet + Score sheet (8/7/6/9 -> 7.60)
            client.send("TRACKING_COMMENT_SAVE", instructor.token(), Map.of(
                    "dossierId", dossierId, "generalComment", "Thái độ nghiêm túc, chủ động.", "submit", true));
            JsonNode scoreSheet = client.send("TRACKING_SCORE_SAVE", instructor.token(), Map.of(
                    "dossierId", dossierId, "generalComment", "Đạt chuẩn chuyên môn.", "submit", true,
                    "scores", List.of(
                            Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", 8, "comment", "Tốt"),
                            Map.of("criterionId", criteria.get(1).path("id").asLong(), "score", 7, "comment", "Khá"),
                            Map.of("criterionId", criteria.get(2).path("id").asLong(), "score", 6, "comment", "Đạt"),
                            Map.of("criterionId", criteria.get(3).path("id").asLong(), "score", 9, "comment", "Xuất sắc")))).payload();
            assertThat(scoreSheet.path("computedScore").decimalValue()).isEqualByComparingTo("7.60");

            // Step 13: Update schedule to HOAN_THANH
            JsonNode doneSched = client.send("TRACKING_SCHEDULE_UPDATE", manager.token(), Map.of(
                    "scheduleId", scheduleId, "startDate", today.toString(), "endDate", today.plusDays(14).toString(),
                    "task", "Phát triển tính năng thực tập", "expectedDeliverable", "Bản demo + test", "status", "HOAN_THANH")).payload();
            assertThat(doneSched.path("status").asText()).isEqualTo("HOAN_THANH");

            // Step 14: Unit summary -> Unit confirm -> Student final report -> Final checklist -> Faculty review/approve -> Academic record
            String unitEv = "asset:" + UnifiedEvidenceClient.uploadFile(client, unitRep.token(), "ho-so", dossierId, evFile, "XAC_NHAN_DON_VI").path("id").asText();
            String reportEv = "asset:" + UnifiedEvidenceClient.uploadFile(client, student.token(), "ho-so", dossierId, evFile, "BAO_CAO").path("id").asText();
            client.send("WF_DOSSIER_ADJUST", manager.token(), Map.of("dossierId", dossierId, "command", Map.of(
                    "action", "TONG_HOP_DON_VI", "note", "Tổng hợp đầy đủ hồ sơ đơn vị", "evidence", unitEv)));
            client.send("TRACKING_UNIT_CONFIRM", unitRep.token(), Map.of("dossierId", dossierId, "note", unitEv));
            client.send("WF_FINAL_REPORT", student.token(), Map.of("dossierId", dossierId, "command", Map.of(
                    "action", "NOP_BAO_CAO_CUOI_KY", "note", "Nộp báo cáo cuối kỳ", "evidence", reportEv)));
            client.send("WF_FINAL_CHECKLIST", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                    "action", "GIAO_VU_KIEM_TRA_CUOI_KY", "note", "Đủ 6 đầu mục cuối kỳ", "evidence", reportEv,
                    "checklist", List.of("BAO_CAO", "NHAT_KY", "PHIEU_NHAN_XET", "PHIEU_DIEM", "XAC_NHAN_DON_VI", "DE_CUONG"))));
            client.send("TRACKING_FACULTY_REVIEW", deputyHead.token(), Map.of("dossierId", dossierId, "comment", "Đủ điều kiện công nhận"));
            client.send("TRACKING_FACULTY_APPROVE", head.token(), Map.of("dossierId", dossierId, "approve", true, "reason", "Công nhận kết quả"));
            JsonNode finalResult = client.send("TRACKING_ACADEMIC_RECORD", pdt.token(), Map.of("dossierId", dossierId, "note", "Ghi nhận chính thức")).payload();

            assertThat(finalResult.path("finalScore").decimalValue()).isEqualByComparingTo("7.60");
            assertThat(finalResult.path("conclusion").asText()).isEqualTo("DAT");
            assertThat(finalResult.path("status").asText()).isEqualTo("DA_GHI_NHAN");
            assertThat(statusOf(store, student.accountId(), dossierId)).isEqualTo("HOAN_THANH");

            // Verify audit log captured mutating actions and never exposed raw passwords or session tokens
            Thread.sleep(250);
            Session admin = login(client, "demo_admin");
            JsonNode auditPage = client.send("AUDIT_LOG_LIST", admin.token(), Map.of("page", 0, "pageSize", 100)).payload();
            String auditJson = auditPage.toString();
            assertThat(auditPage.path("total").asLong()).isGreaterThan(0L);
            assertThat(auditJson).contains("TRACKING_SCORE_SAVE");
            assertThat(auditJson).doesNotContain("Demo@12345");
            assertThat(auditJson).doesNotContain(student.token());
        } finally {
            monitoring.close();
        }
    }

    private static String statusOf(DemoStore store, long studentAccountId, long dossierId) throws Exception {
        return store.listWorkflowDossiers(studentAccountId).stream()
                .filter(d -> d.id() == dossierId)
                .findFirst().orElseThrow().status();
    }
}
