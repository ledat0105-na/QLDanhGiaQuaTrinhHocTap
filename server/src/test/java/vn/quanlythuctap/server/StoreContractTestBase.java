package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.theodoi.TrackingStore;
import vn.quanlythuctap.server.theodoi.TrackingStore.IncidentDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.IncidentUpdate;
import vn.quanlythuctap.server.theodoi.TrackingStore.LogDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterionDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScoreLineDraft;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared contract test suite executed identically against DemoStore+DemoTrackingDao
 * and real MySQL 8 MysqlStore+MysqlTrackingDao via the Unified Socket RequestDispatcher.
 */
abstract class StoreContractTestBase {

    protected abstract WorkflowStore store();
    protected abstract TrackingStore tracking();
    protected abstract vn.quanlythuctap.server.model.WorkflowEvidence evidence();
    protected abstract RequestDispatcher dispatcher();

    protected Session login(String username, String password) throws Exception {
        Response r = dispatcher().dispatch("c-contract", "127.0.0.1",
                Request.of("LOGIN", "", Map.of("username", username, "password", password)));
        assertThat(r.success()).as("LOGIN %s failed: %s", username, r.message()).isTrue();
        return ProtocolEnvelope.mapper().treeToValue(r.payload(), Session.class);
    }

    protected JsonNode ok(String action, String token, Object payload) {
        Response r = dispatcher().dispatch("c-contract", "127.0.0.1", Request.of(action, token, payload));
        assertThat(r.success()).as("Action %s failed: %s (%s)", action, r.message(), r.errorCode()).isTrue();
        return r.payload();
    }

    @Test
    void accountAuthAndStudentContractViaSocket() throws Exception {
        // Case-sensitive username parity
        assertThat(store().byUsername("Demo01")).isNull();
        assertThat(store().byUsername("demo01")).isNotNull();
        assertThat(store().findManagedAccountByUsername("demo_admin")).isPresent();

        Session admin = login("demo_admin", "Demo@12345");
        assertThat(ok("ME", admin.token(), null).path("role").asText()).isEqualTo("QUAN_TRI");
        assertThat(ok("ACCOUNT_LIST", admin.token(), Map.of()).size()).isGreaterThanOrEqualTo(10);
        assertThat(ok("DEPARTMENTS", admin.token(), Map.of()).size()).isGreaterThanOrEqualTo(1);
        assertThat(ok("MANAGED_ORGANISATIONS", admin.token(), Map.of()).size()).isGreaterThanOrEqualTo(1);

        // Create & update staff account
        String staffUser = "ct_staff_" + System.nanoTime() % 100_000;
        JsonNode created = ok("ACCOUNT_CREATE", admin.token(), Map.of(
                "username", staffUser,
                "password", "ContractPass1",
                "fullName", "Nhân viên hợp đồng",
                "email", staffUser + "@example.invalid",
                "role", "NHAN_VIEN_DAO_TAO"
        ));
        long createdId = created.path("id").asLong();
        assertThat(createdId).isPositive();
        assertThat(login(staffUser, "ContractPass1").role()).isEqualTo("NHAN_VIEN_DAO_TAO");

        ok("ACCOUNT_UPDATE", admin.token(), Map.of(
                "id", createdId,
                "username", staffUser,
                "password", "",
                "fullName", "Nhân viên hợp đồng updated",
                "email", staffUser + "@example.invalid",
                "role", "NHAN_VIEN_DAO_TAO",
                "status", "HOAT_DONG"
        ));

        // Create & update student profile
        long facultyId = ok("DEPARTMENTS", admin.token(), Map.of()).get(0).path("id").asLong();
        String svCode = "SVCT" + (System.nanoTime() % 100_000);
        String svUser = svCode.toLowerCase();
        JsonNode createdSv = ok("STUDENT_CREATE", admin.token(), Map.of(
                "username", svUser,
                "password", "ContractPass1",
                "fullName", "Sinh viên hợp đồng",
                "email", svUser + "@example.invalid",
                "studentCode", svCode,
                "facultyId", facultyId,
                "className", "CTK99",
                "major", "Công nghệ thông tin",
                "birthDate", "2004-06-15",
                "studyStatus", "DANG_HOC"
        ));
        long svId = createdSv.path("id").asLong();
        assertThat(ok("STUDENT_LIST", admin.token(), Map.of("q", svCode)).size()).isEqualTo(1);
        ok("STUDENT_UPDATE", admin.token(), Map.ofEntries(
                Map.entry("id", svId),
                Map.entry("username", svUser),
                Map.entry("password", ""),
                Map.entry("fullName", "Sinh viên hợp đồng sửa"),
                Map.entry("email", svUser + "@example.invalid"),
                Map.entry("studentCode", svCode),
                Map.entry("facultyId", facultyId),
                Map.entry("className", "CTK99"),
                Map.entry("major", "Công nghệ thông tin"),
                Map.entry("birthDate", "2004-06-15"),
                Map.entry("studyStatus", "DANG_HOC")
        ));

        ok("LOGOUT", admin.token(), null);
    }

    @Test
    void planRoundEligibilityAndCreditContractViaSocket() throws Exception {
        Session pdt = login("demo_pdt", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");

        long facultyId = ok("DEPARTMENTS", pdt.token(), Map.of()).get(0).path("id").asLong();
        assertThat(ok("STUDENTS", pdt.token(), Map.of("departmentId", facultyId)).size()).isGreaterThanOrEqualTo(1);
        assertThat(ok("PLAN_ROUNDS", pdt.token(), Map.of()).size()).isGreaterThanOrEqualTo(1);
        assertThat(ok("ORGANISATIONS", pdt.token(), Map.of()).size()).isGreaterThanOrEqualTo(1);

        // Credit threshold + entry + deputy verification + history + preliminary transfer to Faculty
        JsonNode creditView = ok("WF_CREDIT_CLASS_VIEW", pdt.token(), Map.of());
        assertThat(creditView.path("records").size()).isGreaterThanOrEqualTo(1);
        JsonNode firstStudent = creditView.path("records").get(0);
        long studentId = firstStudent.path("studentId").asLong();
        String major = firstStudent.path("major").asText("Công nghệ thông tin");

        ok("WF_CREDIT_THRESHOLD_SAVE", deputyPdt.token(), Map.of("major", major, "requiredCredits", 90));
        ok("WF_CREDIT_SAVE", pdt.token(), Map.of("studentId", studentId, "credits", 105, "note", "Đạt hợp đồng"));
        ok("WF_CREDIT_VERIFY", deputyPdt.token(), Map.of("studentId", studentId, "approved", true, "reason", "Xác minh đạt"));
        assertThat(ok("WF_CREDIT_HISTORY", pdt.token(), Map.of("studentId", studentId)).size()).isGreaterThanOrEqualTo(2);

        // Ensure at least one student is preliminarily qualified & transferred to Faculty (prerequisite for CREATE_PLAN_ROUND)
        if (vn.quanlythuctap.server.model.WorkflowFlow.qualified(store(), facultyId).isEmpty()) {
            Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
            String evHocVu = "asset:" + evidence().upload(pdt.accountId(), "sinh-vien", studentId, "bang-diem.txt", "HOC_VU", "Dat".getBytes()).id();
            String evCtsv = "asset:" + evidence().upload(ctsv.accountId(), "sinh-vien", studentId, "ren-luyen.txt", "CTSV", "Dat".getBytes()).id();
            ok("WF_CREDIT_PROPOSE", pdt.token(), Map.of("studentIds", List.of(studentId), "note", "Đề xuất từ danh sách tín chỉ đạt"));
            ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", studentId, "command", Map.of("action", "SO_BO_DAO_TAO", "result", "DAT", "note", "Đạt học vụ", "evidence", evHocVu)));
            ok("WF_PRELIMINARY", deputyPdt.token(), Map.of("studentId", studentId, "command", Map.of("action", "SO_BO_DAO_TAO", "result", "DAT", "note", "Phó phòng ĐT duyệt", "evidence", evHocVu)));
            ok("WF_PRELIMINARY", ctsv.token(), Map.of("studentId", studentId, "command", Map.of("action", "SO_BO_CTSV", "result", "DAT", "note", "Đạt CTSV", "evidence", evCtsv)));
            ok("WF_PRELIMINARY", deputyCtsv.token(), Map.of("studentId", studentId, "command", Map.of("action", "SO_BO_CTSV", "result", "DAT", "note", "Phó phòng CTSV duyệt", "evidence", evCtsv)));
            ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", studentId, "command", Map.of("action", "BAN_GIAO_KHOA", "note", "Bàn giao khoa", "evidence", evHocVu)));
        }

        // Create plan round (GIAO_VU) -> send for approval -> deputy head reviews -> head approves -> PDT opens registration
        LocalDate base = LocalDate.now().plusDays(10);
        JsonNode round = ok("CREATE_PLAN_ROUND", clerk.token(), Map.of(
                "departmentId", facultyId,
                "name", "Đợt hợp đồng " + (System.nanoTime() % 100_000),
                "semester", "HK2",
                "schoolYear", "2026-2027",
                "startDate", base.toString(),
                "endDate", base.plusDays(60).toString(),
                "opensAt", LocalDateTime.now().minusDays(1).withNano(0).toString(),
                "closesAt", LocalDateTime.now().plusDays(10).withNano(0).toString(),
                "reportAt", LocalDateTime.now().plusDays(75).withNano(0).toString(),
                "proposal", "Đề xuất kế hoạch hợp đồng"
        ));
        long roundId = round.path("id").asLong();
        assertThat(roundId).isPositive();
        ok("CHANGE_PLAN_ROUND_STATUS", clerk.token(), Map.of("roundId", roundId, "status", "CHO_PHE_DUYET"));
        ok("WF_PLAN_STEP", deputyHead.token(), Map.of("roundId", roundId, "command", Map.of("action", "THAM_DINH_KE_HOACH", "note", "Phó khoa rà soát đạt", "evidence", "Biên bản")));
        ok("CHANGE_PLAN_ROUND_STATUS", head.token(), Map.of("roundId", roundId, "status", "DA_PHE_DUYET"));
        ok("CHANGE_PLAN_ROUND_STATUS", pdt.token(), Map.of("roundId", roundId, "status", "MO_DANG_KY"));

        // Notifications
        JsonNode notifs = ok("NOTIFICATIONS_LIST", pdt.token(), Map.of());
        assertThat(notifs.has("unreadCount")).isTrue();
        ok("NOTIFICATIONS_READ", pdt.token(), Map.of());
    }

    @Test
    void dossierWorkflowAndGradeContractViaSocket() throws Exception {
        Session pdt = login("demo_pdt", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        assertThat(ok("DOSSIERS", pdt.token(), Map.of()).isArray()).isTrue();
        assertThat(ok("WF_CASES", pdt.token(), Map.of()).isArray()).isTrue();
        assertThat(ok("WF_CANDIDATES", pdt.token(), Map.of()).isArray()).isTrue();
        assertThat(ok("WF_ROUNDS", pdt.token(), Map.of()).isArray()).isTrue();

        // Grade lifecycle over socket: configure components -> save scores -> preview
        JsonNode groups = ok("GRADE_GROUPS", gv.token(), Map.of());
        assertThat(groups.size()).isGreaterThanOrEqualTo(1);
        long roundId = groups.get(0).path("roundId").asLong();
        JsonNode sheet = ok("GRADE_VIEW", gv.token(), Map.of("roundId", roundId));
        assertThat(sheet.isObject()).isTrue();
        long rev = sheet.path("revision").asLong(0);
        JsonNode configured = ok("GRADE_CONFIGURE", gv.token(), Map.of(
                "roundId", roundId,
                "revision", rev,
                "components", List.of(
                        Map.of("name", "Quá trình", "maximum", 10, "weight", 40),
                        Map.of("name", "Báo cáo", "maximum", 10, "weight", 60)
                )
        ));
        long rev2 = configured.path("revision").asLong(rev + 1);
        var draftRows = new java.util.ArrayList<Map<String, Object>>();
        for (JsonNode row : configured.path("rows")) {
            draftRows.add(Map.of(
                    "dossierId", row.path("dossierId").asLong(),
                    "scores", List.of(8, 9),
                    "comments", "Đạt hợp đồng"
            ));
        }
        ok("GRADE_SAVE", gv.token(), Map.of("roundId", roundId, "revision", rev2, "rows", draftRows));
        assertThat(ok("GRADE_PREVIEW", gv.token(), Map.of("roundId", roundId))).isNotNull();
    }

    @Test
    void trackingFullLifecycleContract() throws Exception {
        Session student = login("demo01", "Demo@12345");
        Session advisor = login("demo_gv", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");

        var report = tracking().getProgressReport(pdt.accountId(), null);
        assertThat(report.items()).isNotEmpty();
        var accounts = store().listManagedAccounts();
        // Pick a practicing dossier with outline & clean resultStatus (dossier #5 in MySQL seed, #1 in DemoStore)
        var item = report.items().stream()
                .filter(d -> d.dossierId() == 5L && d.outlineId() != null)
                .findFirst()
                .orElseGet(() -> report.items().stream()
                        .filter(d -> "DANG_THUC_TAP".equals(d.dossierStatus()) && d.outlineId() != null)
                        .findFirst()
                        .orElse(report.items().get(0)));
        long dossierId = item.dossierId();
        long roundId = item.roundId();
        long studentAccId = item.studentAccountId();

        var assignees = tracking().listTrackingAssignees(pdt.accountId(), dossierId);
        assertThat(assignees).isNotEmpty();
        String dossierSuffix = String.format("%02d", dossierId);
        long unitRepId = accounts.stream()
                .filter(a -> ("demo_donvi" + dossierSuffix).equals(a.username()) || "demo_donvi".equals(a.username()))
                .map(WorkflowStore.ManagedAccount::id)
                .findFirst()
                .orElseGet(() -> accounts.stream()
                        .filter(a -> "HOAT_DONG".equals(a.status()) && "DON_VI_THUC_TAP".equals(a.role()))
                        .map(WorkflowStore.ManagedAccount::id).findFirst().orElseThrow());
        long unitInstructorId = accounts.stream()
                .filter(a -> ("demo_huongdan" + dossierSuffix).equals(a.username()) || "demo_huongdan".equals(a.username()))
                .map(WorkflowStore.ManagedAccount::id)
                .findFirst()
                .orElseGet(() -> assignees.stream()
                        .filter(a -> "NGUOI_HUONG_DAN".equals(a.role()))
                        .map(TrackingStore.AssigneeOption::accountId).findFirst().orElseThrow());

        // 1. Schedule CRUD (assigned supervisor / admin creates schedule)
        LocalDate start = item.actualStartDate() != null ? item.actualStartDate() : LocalDate.now();
        var createdSchedule = tracking().createSchedule(advisor.accountId(), dossierId, new ScheduleDraft(
                start, start.plusDays(6), "Tuần hợp đồng", "Báo cáo tuần", "DU_KIEN"));
        assertThat(createdSchedule.id()).isPositive();
        var updatedSchedule = tracking().updateSchedule(advisor.accountId(), createdSchedule.id(), new ScheduleDraft(
                start, start.plusDays(6), "Tuần hợp đồng cập nhật", "Báo cáo tuần v2", "DANG_THUC_HIEN"));
        assertThat(updatedSchedule.task()).contains("cập nhật");
        assertThat(tracking().listSchedules(studentAccId, dossierId)).isNotEmpty();

        // 2. Logs & attendance deduplication + confirmation
        LocalDate logDay = start.plusDays(1);
        var log1 = tracking().createLog(studentAccId, dossierId, new LogDraft(
                createdSchedule.id(), logDay, "Công việc sáng", "Hoàn thành API",
                logDay.atTime(8, 0), logDay.atTime(12, 0), "minh-chung-1.png"));
        tracking().updateLog(studentAccId, log1.id(), new LogDraft(
                createdSchedule.id(), logDay, "Công việc sáng cập nhật", "Hoàn thành API v2",
                logDay.atTime(8, 0), logDay.atTime(12, 0), "minh-chung-1b.png"));
        LocalDate logDay2 = start.plusDays(2);
        tracking().createLog(studentAccId, dossierId, new LogDraft(
                createdSchedule.id(), logDay2, "Công việc ngày 2", "Viết test",
                logDay2.atTime(8, 30), logDay2.atTime(17, 0), "minh-chung-2.png"));
        tracking().confirmLog(advisor.accountId(), log1.id(), "CO_MAT", "Đạt yêu cầu");
        var logsView = tracking().listLogsAndAttendance(advisor.accountId(), dossierId);
        assertThat(logsView.logs()).isNotEmpty();
        assertThat(logsView.attendance().presentDays()).isGreaterThanOrEqualTo(1);

        // 3. Incidents CRUD + History
        var inc = tracking().createIncident(studentAccId, dossierId, new IncidentDraft(
                "SU_CO", "Cần hỗ trợ môi trường test", advisor.accountId(), ""));
        assertThat(inc.id()).isPositive();
        tracking().updateIncident(advisor.accountId(), inc.id(),
                new IncidentUpdate(advisor.accountId(), "Đã cấp quyền môi trường", "DA_XU_LY"));
        assertThat(tracking().listIncidents(pdt.accountId(), dossierId)).isNotEmpty();
        assertThat(tracking().listDossierHistory(pdt.accountId(), dossierId)).isNotEmpty();

        // 4. Rubric criteria + Comment sheet + Score sheet + 3-tier result approval
        var criteria = tracking().saveRubricCriteria(pdt.accountId(), roundId, List.of(
                new RubricCriterionDraft("Chuyên cần", new BigDecimal("10.00"), new BigDecimal("20.00"), 1),
                new RubricCriterionDraft("Kỹ năng", new BigDecimal("10.00"), new BigDecimal("40.00"), 2),
                new RubricCriterionDraft("Báo cáo", new BigDecimal("10.00"), new BigDecimal("40.00"), 3)
        ));
        assertThat(tracking().listRubricCriteria(pdt.accountId(), roundId)).hasSize(3);

        tracking().saveCommentSheet(advisor.accountId(), dossierId, "Sinh viên chăm chỉ, hoàn thành tốt.", true);
        tracking().saveScoreSheet(advisor.accountId(), dossierId, "Đạt chuẩn đầu ra.", true, List.of(
                new ScoreLineDraft(criteria.get(0).id(), new BigDecimal("8.00"), "Tốt"),
                new ScoreLineDraft(criteria.get(1).id(), new BigDecimal("8.50"), "Khá tốt"),
                new ScoreLineDraft(criteria.get(2).id(), new BigDecimal("9.00"), "Xuất sắc")
        ));
        var bundle = tracking().getEvaluationBundle(pdt.accountId(), dossierId);
        assertThat(bundle.commentSheets()).isNotEmpty();
        assertThat(bundle.scoreSheets()).isNotEmpty();

        // Confirm all unconfirmed logs & mark all schedules HOAN_THANH before unit confirmation
        for (var l : tracking().listLogsAndAttendance(advisor.accountId(), dossierId).logs()) {
            if (l.confirmedById() == null) {
                tracking().confirmLog(advisor.accountId(), l.id(), "CO_MAT", "Đã xác nhận");
            }
        }
        for (var sc : tracking().listSchedules(advisor.accountId(), dossierId)) {
            if (!"HOAN_THANH".equals(sc.status())) {
                tracking().updateSchedule(advisor.accountId(), sc.id(), new ScheduleDraft(
                        sc.startDate(), sc.endDate(), sc.task(), sc.expectedDeliverable(), "HOAN_THANH"));
            }
        }

        // Ensure signed DE_CUONG exists in document store for WorkflowIntegrity.finalSnapshot
        if (store().documents().read(dossierId).stream().noneMatch(v -> "DE_CUONG".equals(v.type()) && "DA_KY".equals(v.status()))) {
            var evt = new vn.quanlythuctap.api.DocumentTypes.Event(
                    studentAccId, "SIGN", "Hợp đồng", java.time.LocalDateTime.now().toString());
            var doc = new vn.quanlythuctap.api.DocumentTypes.Version(
                    dossierId, "DC-" + dossierId, 1, "DE_CUONG", "Đề cương hợp đồng",
                    "Mục tiêu", "Nội dung", "Sản phẩm", "",
                    "hash-contract-" + dossierId, "DA_KY", studentAccId, java.time.LocalDateTime.now().toString(),
                    List.of(), null, null, null, null, List.of(evt));
            store().documents().change(dossierId, old -> List.of(doc));
        }
        String outlineSnap = vn.quanlythuctap.server.model.WorkflowIntegrity.outline(store(), dossierId);

        // Upload real evidence file + mark manager summary & final checklist complete so 3-tier approval runs cleanly
        String evSummary = "asset:" + evidence().upload(unitRepId, "ho-so", dossierId, "tong-hop.txt", "XAC_NHAN_DON_VI", "Xac nhan hoan thanh".getBytes()).id();
        store().pipeline().change(vn.quanlythuctap.server.model.WorkflowPipeline.dossier(dossierId),
                (c, old) -> old.transfer(store().activeActor(unitRepId), "TONG_HOP_DON_VI", List.of(),
                        "Tổng hợp đơn vị", evSummary, Map.of(
                                "managerSummary", evSummary,
                                "finalOutline", outlineSnap,
                                "finalChecklistFor", evSummary,
                                "specialistFinalFor", evSummary,
                                "stage", "CHO_DON_VI_XAC_NHAN")));

        var r1 = tracking().unitConfirmResult(unitRepId, dossierId, evSummary);
        assertThat(r1.status()).isEqualTo("CHO_PHE_DUYET_KHOA");
        // Clerk completes final checklist for the current unit confirmation
        long clerkAccId = login("demo_giaovu", "Demo@12345").accountId();
        String conf = store().pipeline().read(vn.quanlythuctap.server.model.WorkflowPipeline.dossier(dossierId)).get("confirmation");
        store().pipeline().change(vn.quanlythuctap.server.model.WorkflowPipeline.dossier(dossierId),
                (c, old) -> old.transfer(store().activeActor(clerkAccId),
                        "CHECKLIST_CUOI_KY", List.of(), "Đủ hồ sơ cuối kỳ", evSummary,
                        Map.of("finalChecklistFor", conf, "finalOutline", outlineSnap)));
        tracking().facultyReviewResult(deputyHead.accountId(), dossierId, "Phó khoa rà soát đạt");
        var r2 = tracking().facultyApproveResult(head.accountId(), dossierId, true, "Trưởng khoa phê duyệt");
        assertThat(r2.status()).isEqualTo("CHO_GHI_NHAN");
        var r3 = tracking().academicRecordResult(pdt.accountId(), dossierId, "Phòng Đào tạo công nhận");
        assertThat(r3.status()).isEqualTo("DA_GHI_NHAN");
    }
}
