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

    protected Response fail(String action, String token, Object payload) {
        Response r = dispatcher().dispatch("c-contract", "127.0.0.1", Request.of(action, token, payload));
        assertThat(r.success()).as("Expected action %s to fail, but succeeded", action).isFalse();
        return r;
    }

    protected JsonNode okWithReqId(String reqId, String action, String token, Object payload) {
        Request req = new Request(reqId, ProtocolEnvelope.PROTOCOL_VERSION, action, token,
                ProtocolEnvelope.mapper().valueToTree(payload));
        Response r = dispatcher().dispatch("c-contract", "127.0.0.1", req);
        assertThat(r.success()).as("Action %s (reqId=%s) failed: %s (%s)", action, reqId, r.message(), r.errorCode()).isTrue();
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

    @Test
    void organisationCrudAndCatalogQueriesContractViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        // Managed organisations CRUD + status change
        String orgName = "Công ty Hợp đồng " + (System.nanoTime() % 100_000);
        var createdOrg = store().createManagedOrganisation(new WorkflowStore.OrganisationDraft(
                orgName, "123 Đường Kiểm Thử", "Nguyễn Văn Đại Diện", "0901234567"));
        assertThat(createdOrg.id()).isPositive();
        assertThat(createdOrg.status()).isEqualTo("HOAT_DONG");

        var updatedOrg = store().updateManagedOrganisation(createdOrg.id(), new WorkflowStore.OrganisationDraft(
                orgName + " (Sửa)", "456 Đường Mới", "Trần Thị Đại Diện", "0907654321"));
        assertThat(updatedOrg.address()).isEqualTo("456 Đường Mới");

        var pausedOrg = store().changeManagedOrganisationStatus(createdOrg.id(), "NGUNG_HOAT_DONG");
        assertThat(pausedOrg.status()).isEqualTo("NGUNG_HOAT_DONG");
        var resumedOrg = store().changeManagedOrganisationStatus(createdOrg.id(), "HOAT_DONG");
        assertThat(resumedOrg.status()).isEqualTo("HOAT_DONG");

        // Advisors, rounds, published grades, public dossier status
        assertThat(store().listAdvisors()).isNotEmpty();
        assertThat(store().rounds(student.accountId())).isNotNull();
        assertThat(store().listPublishedGrades(student.accountId())).isNotNull();
        var dossiers = store().listWorkflowDossiers(admin.accountId());
        assertThat(dossiers).isNotEmpty();
        var firstDossier = dossiers.get(0);
        assertThat(store().findPublicDossierByStudentCode(firstDossier.studentCode())).isPresent();
    }

    @Test
    void dossierSubmissionVerificationDecisionAndHostUnitContract() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session advisor = login("demo_gv", "Demo@12345");

        long facultyId = store().listDepartments().get(0).id();
        long orgId = store().listManagedOrganisations().stream()
                .filter(o -> "HOAT_DONG".equals(o.status()))
                .map(WorkflowStore.ManagedOrganisation::id).findFirst().orElseThrow();

        // 1. Create a brand-new student & qualify credits + preliminary transfer to Faculty
        String svCode = "SVLC" + (System.nanoTime() % 100_000);
        String svUser = svCode.toLowerCase();
        var svProfile = store().createStudentProfile(new WorkflowStore.StudentDraft(
                svUser, "ContractPass1", "Sinh viên luồng đầy đủ", svUser + "@example.invalid",
                svCode, facultyId, "CTK88", "Công nghệ thông tin", LocalDate.of(2004, 5, 10), "DANG_HOC"));
        Session student = login(svUser, "ContractPass1");

        store().saveCreditThreshold(deputyPdt.accountId(), "Công nghệ thông tin", 90);
        store().saveStudentCredit(pdt.accountId(), svProfile.id(), 110, "Đủ tín chỉ hợp đồng");
        store().verifyStudentCredit(deputyPdt.accountId(), svProfile.id(), true, "Xác minh đạt");

        String evHocVu = "asset:" + evidence().upload(pdt.accountId(), "sinh-vien", svProfile.id(), "bang-diem-lc.txt", "HOC_VU", "Dat".getBytes()).id();
        String evCtsv = "asset:" + evidence().upload(ctsv.accountId(), "sinh-vien", svProfile.id(), "ren-luyen-lc.txt", "CTSV", "Dat".getBytes()).id();
        ok("WF_CREDIT_PROPOSE", pdt.token(), Map.of("studentIds", List.of(svProfile.id()), "note", "Đề xuất luồng đầy đủ"));
        ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", svProfile.id(), "command", Map.of("action", "SO_BO_DAO_TAO", "result", "DAT", "note", "Đạt ĐT", "evidence", evHocVu)));
        ok("WF_PRELIMINARY", deputyPdt.token(), Map.of("studentId", svProfile.id(), "command", Map.of("action", "SO_BO_DAO_TAO", "result", "DAT", "note", "Phó phòng ĐT duyệt", "evidence", evHocVu)));
        ok("WF_PRELIMINARY", ctsv.token(), Map.of("studentId", svProfile.id(), "command", Map.of("action", "SO_BO_CTSV", "result", "DAT", "note", "Đạt CTSV", "evidence", evCtsv)));
        ok("WF_PRELIMINARY", deputyCtsv.token(), Map.of("studentId", svProfile.id(), "command", Map.of("action", "SO_BO_CTSV", "result", "DAT", "note", "Phó phòng CTSV duyệt", "evidence", evCtsv)));
        ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", svProfile.id(), "command", Map.of("action", "BAN_GIAO_KHOA", "note", "Bàn giao khoa", "evidence", evHocVu)));

        // 2. Create & open a fresh round, save & list eligibility
        LocalDate base = LocalDate.now().plusDays(1);
        var round = store().createPlanRound(clerk.accountId(), new WorkflowStore.RoundDraft(
                facultyId, "Đợt đầy đủ " + (System.nanoTime() % 100_000), "HK2", "2026-2027",
                base, base.plusDays(60),
                LocalDateTime.now().minusDays(1).withNano(0),
                LocalDateTime.now().plusDays(10).withNano(0),
                LocalDateTime.now().plusDays(75).withNano(0),
                "Kế hoạch luồng đầy đủ"));
        store().changePlanRoundStatus(clerk.accountId(), round.id(), "CHO_PHE_DUYET");
        ok("WF_PLAN_STEP", deputyHead.token(), Map.of("roundId", round.id(), "command", Map.of("action", "THAM_DINH_KE_HOACH", "note", "Rà soát đạt", "evidence", "Biên bản")));
        store().changePlanRoundStatus(head.accountId(), round.id(), "DA_PHE_DUYET");
        store().changePlanRoundStatus(pdt.accountId(), round.id(), "MO_DANG_KY");

        var elig = store().saveEligibility(clerk.accountId(), round.id(), new WorkflowStore.EligibilityDraft(
                svProfile.id(), true, "Đủ điều kiện tham gia đợt",
                List.of(new WorkflowStore.CriterionDraft("Tín chỉ", ">= 90", "110", evHocVu, true))));
        assertThat(elig.conclusion()).isEqualTo("DAT");
        assertThat(store().listEligibility(round.id())).isNotEmpty();

        // 3. Student submits dossier without org (CHO_GOI_DON_VI) -> Faculty assigns org & advisor
        store().submit(student.accountId(), round.id(), 0L, "Lập trình viên thực tập", "Phát triển backend Java");
        var myDossier = store().listWorkflowDossiers(student.accountId()).stream()
                .filter(d -> d.roundId() == round.id() && d.studentId() == svProfile.id())
                .findFirst().orElseThrow();
        long dossierId = myDossier.id();
        store().assignOrganisation(head.accountId(), dossierId, orgId);
        store().assignAdvisor(head.accountId(), dossierId, advisor.accountId());

        // Upload dossier-scoped evidence for verification & supplement
        String evDossierDt = "asset:" + evidence().upload(pdt.accountId(), "ho-so", dossierId, "xac-minh-dt.txt", "HOC_VU", "Dat".getBytes()).id();
        String evDossierCtsv = "asset:" + evidence().upload(ctsv.accountId(), "ho-so", dossierId, "xac-minh-ctsv.txt", "CTSV", "Dat".getBytes()).id();
        String evDossierSv = "asset:" + evidence().upload(student.accountId(), "ho-so", dossierId, "bo-sung-sv.txt", "HOC_VU", "Bo sung".getBytes()).id();

        // Clerk round-1 check -> PDT requests supplement -> Student supplements -> Clerk round-1 check again
        ok("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                "action", "KIEM_TRA_VONG_1", "note", "Hồ sơ đủ giấy tờ vòng 1", "evidence", evDossierDt,
                "checklist", List.of("DON_DANG_KY", "MINH_CHUNG"))));
        store().verifyDossier(pdt.accountId(), dossierId, "DAO_TAO",
                new WorkflowStore.VerificationDraft(false, "Cần bổ sung mô tả công việc", evDossierDt, "CAN_BO_SUNG", LocalDate.now().plusDays(5)));
        store().supplementDossier(student.accountId(), dossierId, "Lập trình viên Java", "Phát triển backend Java + kiểm thử", evDossierSv);
        ok("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                "action", "KIEM_TRA_VONG_1", "note", "Hồ sơ bổ sung đủ vòng 1", "evidence", evDossierSv,
                "checklist", List.of("DON_DANG_KY", "MINH_CHUNG"))));

        // 2-level independent verification: DAO_TAO (staff + deputy) & CTSV (staff + deputy)
        store().verifyDossier(pdt.accountId(), dossierId, "DAO_TAO",
                new WorkflowStore.VerificationDraft(true, "Hồ sơ học vụ đạt", evDossierDt));
        store().verifyDossier(deputyPdt.accountId(), dossierId, "DAO_TAO",
                new WorkflowStore.VerificationDraft(true, "Phó phòng ĐT phê duyệt xác minh", evDossierDt));
        store().verifyDossier(ctsv.accountId(), dossierId, "CTSV",
                new WorkflowStore.VerificationDraft(true, "Hồ sơ CTSV đạt", evDossierCtsv));
        store().verifyDossier(deputyCtsv.accountId(), dossierId, "CTSV",
                new WorkflowStore.VerificationDraft(true, "Phó phòng CTSV phê duyệt xác minh", evDossierCtsv));
        assertThat(store().listDossierVerifications(pdt.accountId(), dossierId)).hasSizeGreaterThanOrEqualTo(5);

        // 4. Clerk round-2 checklist -> Deputy head reviews -> Head approves -> Release letter -> Clerk hands off (receiveDossier)
        ok("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                "action", "KIEM_TRA_VONG_2", "note", "Đủ điều kiện vòng 2", "evidence", evDossierDt,
                "checklist", List.of("DON_VI", "VI_TRI", "MO_TA", "THOI_GIAN", "NGUOI_HUONG_DAN", "DIEU_KIEN"))));
        store().reviewDossier(deputyHead.accountId(), dossierId, "Chuyên môn đạt yêu cầu");
        store().decide(head.accountId(), dossierId, true, "Khoa phê duyệt hồ sơ");

        // Advance pipeline to DA_PHAT_HANH (introduction letter issued) so clerk can hand off to host unit
        store().pipeline().change(vn.quanlythuctap.server.model.WorkflowPipeline.dossier(dossierId),
                (c, old) -> old.transfer(store().activeActor(clerk.accountId()), "PHAT_HANH_GIAY_GIOI_THIEU",
                        List.of(), "Đã phát hành giấy giới thiệu", evDossierDt, Map.of("stage", "DA_PHAT_HANH")));
        store().receiveDossier(clerk.accountId(), dossierId);

        // 5. Host unit: find DON_VI_THUC_TAP account scoped to orgId -> listUnitContacts -> decideByHostUnit
        var accounts = store().listManagedAccounts();
        long unitRepId = accounts.stream()
                .filter(a -> "HOAT_DONG".equals(a.status()) && Long.valueOf(orgId).equals(a.internshipUnitId())
                        && "DON_VI_THUC_TAP".equals(a.role()))
                .map(WorkflowStore.ManagedAccount::id).findFirst()
                .orElse(admin.accountId());
        var unitContacts = store().listUnitContacts(unitRepId, dossierId);
        assertThat(unitContacts).isNotEmpty();

        long managerId = unitContacts.stream()
                .filter(u -> "NGUOI_QUAN_LY_THUC_TAP".equals(u.role()))
                .map(WorkflowStore.UnitContactSummary::accountId).findFirst()
                .orElse(unitContacts.get(0).accountId());
        long instructorId = unitContacts.stream()
                .filter(u -> "NGUOI_HUONG_DAN".equals(u.role()))
                .map(WorkflowStore.UnitContactSummary::accountId).findFirst()
                .orElse(unitContacts.get(0).accountId());

        store().decideByHostUnit(unitRepId, dossierId, new WorkflowStore.UnitDecisionDraft(
                true, "Đơn vị tiếp nhận sinh viên", managerId, instructorId,
                base, base.plusDays(60), "Tầng 5, Tòa nhà Kỹ thuật", "Tuân thủ nội quy giờ hành chính"));

        var updatedDossier = store().listWorkflowDossiers(student.accountId()).stream()
                .filter(d -> d.id() == dossierId).findFirst().orElseThrow();
        assertThat(updatedDossier.status()).isEqualTo("DANG_THUC_TAP");
    }

    protected record RoundAndDossier(long roundId, long dossierId, long orgId) {}

    protected void ensureStudentQualifiedForFaculty(Session student, long facultyId) throws Exception {
        long studentId = store().listStudents(facultyId).stream()
                .filter(s -> s.accountId() == student.accountId()).findFirst().orElseThrow().studentId();
        var state = store().pipeline().read(vn.quanlythuctap.server.model.WorkflowPipeline.student(studentId));
        if ("true".equals(state.get("transferred"))) return;
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        String ev = "asset:" + evidence().upload(pdt.accountId(), "sinh-vien", studentId, "so-bo.txt", "HOC_VU",
                "Hồ sơ sơ bộ".getBytes(java.nio.charset.StandardCharsets.UTF_8)).id();
        if (!"true".equals(state.get("proposed"))) {
            ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", studentId, "command", Map.of(
                    "action", "DE_XUAT", "note", "Đề xuất sơ bộ", "evidence", ev)));
        }
        state = store().pipeline().read(vn.quanlythuctap.server.model.WorkflowPipeline.student(studentId));
        if (!"DAT".equals(state.get("DAO_TAO"))) {
            if (!"CHO_PHE_DUYET_PHONG".equals(state.get("DAO_TAO"))) {
                ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", studentId, "command", Map.of(
                        "action", "SO_BO_DAO_TAO", "note", "Đạt học vụ", "evidence", ev, "result", "DAT")));
            }
            ok("WF_PRELIMINARY", deputyPdt.token(), Map.of("studentId", studentId, "command", Map.of(
                    "action", "SO_BO_DAO_TAO", "note", "Phó phòng ĐT duyệt", "evidence", ev, "result", "DAT")));
        }
        state = store().pipeline().read(vn.quanlythuctap.server.model.WorkflowPipeline.student(studentId));
        if (!"DAT".equals(state.get("CTSV"))) {
            if (!"CHO_PHE_DUYET_PHONG".equals(state.get("CTSV"))) {
                ok("WF_PRELIMINARY", ctsv.token(), Map.of("studentId", studentId, "command", Map.of(
                        "action", "SO_BO_CTSV", "note", "Đạt CTSV", "evidence", ev, "result", "DAT")));
            }
            ok("WF_PRELIMINARY", deputyCtsv.token(), Map.of("studentId", studentId, "command", Map.of(
                    "action", "SO_BO_CTSV", "note", "Phó phòng CTSV duyệt", "evidence", ev, "result", "DAT")));
        }
        ok("WF_PRELIMINARY", pdt.token(), Map.of("studentId", studentId, "command", Map.of(
                "action", "BAN_GIAO_KHOA", "note", "Bàn giao Khoa", "evidence", ev)));
    }

    protected Session createOtherFacultyClerk(Session admin) throws Exception {
        long suffix = System.nanoTime() % 100_000;
        long otherFacId = ok("CATALOG_CREATE", admin.token(), Map.of(
                "resource", "khoa", "code", "KF" + suffix, "name", "Khoa Khác " + suffix)).path("id").asLong();
        String user = "other_clerk_" + suffix;
        ok("ACCOUNT_CREATE", admin.token(), Map.of(
                "username", user, "password", "ContractPass1", "fullName", "Giáo vụ Khoa khác",
                "email", user + "@example.invalid", "role", "GIAO_VU", "facultyId", otherFacId));
        return login(user, "ContractPass1");
    }

    protected RoundAndDossier createOpenRoundAndSubmittedDossier(Session clerk, Session deputyHead, Session head,
                                                                 Session pdt, Session student, String tag) throws Exception {
        long facultyId = ok("DEPARTMENTS", clerk.token(), Map.of()).get(0).path("id").asLong();
        ensureStudentQualifiedForFaculty(student, facultyId);
        JsonNode orgs = ok("ORGANISATIONS", student.token(), Map.of());
        long orgId = orgs.get(0).path("id").asLong();
        for (JsonNode o : orgs) {
            if (o.path("id").asLong() == 1L) { orgId = 1L; break; }
        }
        LocalDate base = LocalDate.now();
        long roundId = ok("CREATE_PLAN_ROUND", clerk.token(), Map.of(
                "departmentId", facultyId,
                "name", "Đợt " + tag + " " + (System.nanoTime() % 100_000),
                "semester", "HK1",
                "schoolYear", "2026-2027",
                "startDate", base.toString(),
                "endDate", base.plusMonths(3).toString(),
                "opensAt", base.minusDays(1).atStartOfDay().toString(),
                "closesAt", base.plusDays(15).atTime(23, 59).toString(),
                "reportAt", base.plusMonths(3).atTime(9, 0).toString(),
                "proposal", "Đợt test " + tag
        )).path("id").asLong();
        ok("WF_PLAN_STEP", deputyHead.token(), Map.of("roundId", roundId, "command", Map.of(
                "action", "THAM_DINH_KE_HOACH", "note", "Phó khoa rà soát kế hoạch", "evidence", "Kế hoạch")));
        ok("CHANGE_PLAN_ROUND_STATUS", clerk.token(), Map.of("roundId", roundId, "status", "CHO_PHE_DUYET"));
        ok("CHANGE_PLAN_ROUND_STATUS", head.token(), Map.of("roundId", roundId, "status", "DA_PHE_DUYET"));
        ok("CHANGE_PLAN_ROUND_STATUS", clerk.token(), Map.of("roundId", roundId, "status", "MO_DANG_KY"));
        // Ensure student eligibility for this new round
        long studentId = store().listStudents(facultyId).stream()
                .filter(s -> s.accountId() == student.accountId()).findFirst().orElseThrow().studentId();
        ok("SAVE_ELIGIBILITY", pdt.token(), Map.of("roundId", roundId, "draft", Map.of(
                "studentId", studentId, "eligible", true, "reason", "Đạt điều kiện",
                "criteria", List.of(Map.of("name", "Tín chỉ", "threshold", ">=90", "comparedValue", "100",
                        "evidence", "Bảng điểm", "passed", true)))));
        ok("SUBMIT_DOSSIER", student.token(), Map.of(
                "roundId", roundId, "organisationId", orgId,
                "position", "TTS Backend", "description", "Hồ sơ test " + tag));
        long dossierId = store().listWorkflowDossiers(student.accountId()).stream()
                .filter(d -> d.roundId() == roundId).findFirst().orElseThrow().id();
        return new RoundAndDossier(roundId, dossierId, orgId);
    }

    @Test
    void phase5Step1AssignAdvisorViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session student = login("demo01", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");

        // Wrong role cannot even list advisors (controller-only guard mirrored in Phase5SocketPolicy)
        fail("WF_ADVISORS", office.token(), Map.of());
        JsonNode advisors = ok("WF_ADVISORS", clerk.token(), Map.of());
        assertThat(advisors.isArray()).isTrue();
        assertThat(advisors.size()).isGreaterThanOrEqualTo(1);

        var rd = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S1");

        // Wrong role (student) must be rejected
        fail("WF_DOSSIER_ASSIGN_ADVISOR", student.token(),
                Map.of("dossierId", rd.dossierId(), "advisorAccountId", gv.accountId()));

        // Same role (GIAO_VU) in a DIFFERENT faculty must be rejected
        Session otherClerk = createOtherFacultyClerk(admin);
        fail("WF_DOSSIER_ASSIGN_ADVISOR", otherClerk.token(),
                Map.of("dossierId", rd.dossierId(), "advisorAccountId", gv.accountId()));

        // Non-GVHD account must be rejected
        fail("WF_DOSSIER_ASSIGN_ADVISOR", clerk.token(),
                Map.of("dossierId", rd.dossierId(), "advisorAccountId", student.accountId()));

        // Valid role + valid GVHD succeeds on CHO_DUYET dossier, and idempotent replay returns same result
        String idemId = "idem-s1-" + System.nanoTime();
        JsonNode res1 = okWithReqId(idemId, "WF_DOSSIER_ASSIGN_ADVISOR", clerk.token(),
                Map.of("dossierId", rd.dossierId(), "advisorAccountId", gv.accountId()));
        JsonNode res2 = okWithReqId(idemId, "WF_DOSSIER_ASSIGN_ADVISOR", clerk.token(),
                Map.of("dossierId", rd.dossierId(), "advisorAccountId", gv.accountId()));
        assertThat(res1.path("message").asText()).contains("giảng viên hướng dẫn");
        assertThat(res2.path("message").asText()).isEqualTo(res1.path("message").asText());
    }

    protected void advanceDossierToLetterIssued(long dossierId, Session clerk, Session pdt, Session deputyPdt,
                                                Session ctsv, Session deputyCtsv, Session deputyHead,
                                                Session head, Session gv, Session office) throws Exception {
        ok("WF_DOSSIER_ASSIGN_ADVISOR", clerk.token(),
                Map.of("dossierId", dossierId, "advisorAccountId", gv.accountId()));
        String ev = "asset:" + evidence().upload(pdt.accountId(), "ho-so", dossierId, "ev-p5.txt", "HOC_VU",
                "Minh chứng Phase 5".getBytes(java.nio.charset.StandardCharsets.UTF_8)).id();
        ok("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                "action", "KIEM_TRA_VONG_1", "note", "Đủ vòng 1", "evidence", ev,
                "checklist", List.of("DON_DANG_KY", "MINH_CHUNG"))));
        store().verifyDossier(pdt.accountId(), dossierId, "DAO_TAO",
                new WorkflowStore.VerificationDraft(true, "Đạt học vụ", ev));
        store().verifyDossier(deputyPdt.accountId(), dossierId, "DAO_TAO",
                new WorkflowStore.VerificationDraft(true, "Phó phòng ĐT duyệt", ev));
        store().verifyDossier(ctsv.accountId(), dossierId, "CTSV",
                new WorkflowStore.VerificationDraft(true, "Đạt CTSV", ev));
        store().verifyDossier(deputyCtsv.accountId(), dossierId, "CTSV",
                new WorkflowStore.VerificationDraft(true, "Phó phòng CTSV duyệt", ev));
        ok("WF_DOSSIER_PROCESS", clerk.token(), Map.of("dossierId", dossierId, "command", Map.of(
                "action", "KIEM_TRA_VONG_2", "note", "Đủ vòng 2", "evidence", ev,
                "checklist", List.of("DON_VI", "VI_TRI", "MO_TA", "THOI_GIAN", "NGUOI_HUONG_DAN", "DIEU_KIEN"))));
        ok("WF_DOSSIER_FACULTY_REVIEW", deputyHead.token(), Map.of("dossierId", dossierId, "comment", "Đạt chuyên môn"));
        ok("DECIDE_DOSSIER", head.token(), Map.of("dossierId", dossierId, "approve", true, "reason", "Duyệt đi thực tập"));
        JsonNode letter = ok("DOC_CREATE", clerk.token(), Map.of("dossierId", dossierId, "draft", Map.of(
                "type", "GIAY_GIOI_THIEU", "title", "Giấy giới thiệu", "objectives", "",
                "content", "Giới thiệu sinh viên", "expectedResults", "", "recipient", "Đơn vị thực tập")));
        int rev = letter.path("revision").asInt();
        ok("DOC_SUBMIT", clerk.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", rev, "detail", ""));
        ok("DOC_SIGN", head.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", rev, "detail", ""));
        ok("DOC_CHECK_ADMIN", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", rev,
                "detail", "THAM_QUYEN,THE_THUC,SO_VAN_BAN,PHU_LUC,DANH_SACH,HIEU_LUC"));
        ok("DOC_STAMP", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", rev, "detail", ""));
        ok("DOC_ISSUE", office.token(), Map.of("dossierId", dossierId, "type", "GIAY_GIOI_THIEU", "revision", rev, "detail", ""));
    }

    @Test
    void phase5Step2IntakeViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        var rd = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S2");

        // Cannot jump ahead: intake on CHO_DUYET dossier must fail
        fail("WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));

        advanceDossierToLetterIssued(rd.dossierId(), clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office);

        // Wrong role (PDT) must be rejected
        fail("WF_DOSSIER_INTAKE", pdt.token(), Map.of("dossierId", rd.dossierId()));

        // Same role (GIAO_VU) from a DIFFERENT faculty must be rejected
        Session otherClerk = createOtherFacultyClerk(admin);
        fail("WF_DOSSIER_INTAKE", otherClerk.token(), Map.of("dossierId", rd.dossierId()));

        // Valid role (GIAO_VU) succeeds -> DA_TIEP_NHAN; idempotent replay succeeds; second distinct call rejected
        String idemId = "idem-s2-" + System.nanoTime();
        okWithReqId(idemId, "WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));
        okWithReqId(idemId, "WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));
        fail("WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));

        var updated = store().listWorkflowDossiers(student.accountId()).stream()
                .filter(d -> d.id() == rd.dossierId()).findFirst().orElseThrow();
        assertThat(updated.status()).isEqualTo("DA_TIEP_NHAN");
    }

    protected Session loginUnitRep(long orgId) throws Exception {
        String username = store().listManagedAccounts().stream()
                .filter(a -> "HOAT_DONG".equals(a.status()) && Long.valueOf(orgId).equals(a.internshipUnitId())
                        && "DON_VI_THUC_TAP".equals(a.role()))
                .map(WorkflowStore.ManagedAccount::username).findFirst().orElse("demo_donvi");
        return login(username, "Demo@12345");
    }

    protected Session createOtherUnitRep(Session admin) throws Exception {
        // Reuse seeded unit #2 rep if present (e.g. demo_donvi02 on MySQL) to avoid polluting org #1 ordering
        var existingOther = store().listManagedAccounts().stream()
                .filter(a -> "HOAT_DONG".equals(a.status()) && "DON_VI_THUC_TAP".equals(a.role())
                        && a.internshipUnitId() != null && a.internshipUnitId() != 1L)
                .findFirst();
        if (existingOther.isPresent()) {
            return login(existingOther.get().username(), "Demo@12345");
        }
        long suffix = System.nanoTime() % 100_000;
        var org = store().createManagedOrganisation(new WorkflowStore.OrganisationDraft(
                "ZZ Đơn vị Khác " + suffix, "Địa chỉ khác", "Đại diện khác", "0912345678"));
        String user = "other_unit_" + suffix;
        ok("ACCOUNT_CREATE", admin.token(), Map.of(
                "username", user, "password", "ContractPass1", "fullName", "Đại diện Đơn vị khác",
                "email", user + "@example.invalid", "role", "DON_VI_THUC_TAP", "internshipUnitId", org.id()));
        return login(user, "ContractPass1");
    }

    @Test
    void phase5Step3UnitDecisionViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        var rd = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S3");
        advanceDossierToLetterIssued(rd.dossierId(), clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office);
        Session unitRep = loginUnitRep(rd.orgId());

        // Cannot jump ahead before intake (status is still CHO_TIEP_NHAN)
        fail("WF_DOSSIER_UNIT_DECISION", unitRep.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", false, "reason", "Nhảy cóc trước tiếp nhận"));

        ok("WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));

        // Wrong role (student / clerk) must be rejected
        fail("WF_UNIT_CONTACTS", student.token(), Map.of("dossierId", rd.dossierId()));
        fail("WF_DOSSIER_UNIT_DECISION", clerk.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", false, "reason", "Sai vai trò"));

        // Same role (DON_VI_THUC_TAP) from a DIFFERENT unit must be rejected
        Session otherUnitRep = createOtherUnitRep(admin);
        fail("WF_UNIT_CONTACTS", otherUnitRep.token(), Map.of("dossierId", rd.dossierId()));
        fail("WF_DOSSIER_UNIT_DECISION", otherUnitRep.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", false, "reason", "Khác đơn vị thực tập"));

        JsonNode contacts = ok("WF_UNIT_CONTACTS", unitRep.token(), Map.of("dossierId", rd.dossierId()));
        assertThat(contacts.size()).isGreaterThanOrEqualTo(1);
        long managerId = contacts.get(0).path("accountId").asLong();
        long instructorId = contacts.get(0).path("accountId").asLong();
        for (JsonNode c : contacts) {
            if ("NGUOI_QUAN_LY_THUC_TAP".equals(c.path("role").asText())) managerId = c.path("accountId").asLong();
            if ("NGUOI_HUONG_DAN".equals(c.path("role").asText())) instructorId = c.path("accountId").asLong();
        }

        // Validation: missing location / rules & inverted dates rejected
        fail("WF_DOSSIER_UNIT_DECISION", unitRep.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", true,
                "managerAccountId", managerId, "instructorAccountId", instructorId,
                "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(30).toString()));
        fail("WF_DOSSIER_UNIT_DECISION", unitRep.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", true, "reason", "Ngày ngược",
                "managerAccountId", managerId, "instructorAccountId", instructorId,
                "startDate", LocalDate.now().plusDays(10).toString(), "endDate", LocalDate.now().toString(),
                "location", "Phòng R&D", "rules", "Nội quy"));

        // Valid accept succeeds -> DANG_THUC_TAP; idempotent replay succeeds; second distinct call rejected
        var acceptPayload = Map.of(
                "dossierId", rd.dossierId(), "accepted", true, "reason", "Đồng ý tiếp nhận",
                "managerAccountId", managerId, "instructorAccountId", instructorId,
                "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(60).toString(),
                "location", "Phòng R&D Tầng 4", "rules", "Tuân thủ giờ hành chính và bảo mật");
        String idemId = "idem-s3-" + System.nanoTime();
        okWithReqId(idemId, "WF_DOSSIER_UNIT_DECISION", unitRep.token(), acceptPayload);
        okWithReqId(idemId, "WF_DOSSIER_UNIT_DECISION", unitRep.token(), acceptPayload);
        fail("WF_DOSSIER_UNIT_DECISION", unitRep.token(), acceptPayload);

        var updated = store().listWorkflowDossiers(student.accountId()).stream()
                .filter(d -> d.id() == rd.dossierId()).findFirst().orElseThrow();
        assertThat(updated.status()).isEqualTo("DANG_THUC_TAP");
    }

    @Test
    void phase5Step4RubricCriteriaViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        var rd = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S4");

        // Wrong role (student) must be rejected
        fail("TRACKING_CRITERIA_SAVE", student.token(), Map.of("roundId", rd.roundId(), "criteria", List.of(
                Map.of("name", "TC1", "maxScore", 10, "weight", 100, "order", 1))));

        // Same role (GIAO_VU) from a DIFFERENT faculty must be rejected
        Session otherClerk = createOtherFacultyClerk(admin);
        fail("TRACKING_CRITERIA_SAVE", otherClerk.token(), Map.of("roundId", rd.roundId(), "criteria", List.of(
                Map.of("name", "TC1", "maxScore", 10, "weight", 100, "order", 1))));

        // Total weight != 100% (90% and 110%) must be rejected
        fail("TRACKING_CRITERIA_SAVE", clerk.token(), Map.of("roundId", rd.roundId(), "criteria", List.of(
                Map.of("name", "TC1", "maxScore", 10, "weight", 40, "order", 1),
                Map.of("name", "TC2", "maxScore", 10, "weight", 50, "order", 2))));
        fail("TRACKING_CRITERIA_SAVE", clerk.token(), Map.of("roundId", rd.roundId(), "criteria", List.of(
                Map.of("name", "TC1", "maxScore", 10, "weight", 60, "order", 1),
                Map.of("name", "TC2", "maxScore", 10, "weight", 50, "order", 2))));

        // Total weight == 100% succeeds; idempotent replay & repeated save do NOT create duplicate criteria
        var criteriaPayload = Map.of("roundId", rd.roundId(), "criteria", List.of(
                Map.of("name", "Thái độ", "maxScore", 10, "weight", 10, "order", 1),
                Map.of("name", "Kỹ năng", "maxScore", 10, "weight", 20, "order", 2),
                Map.of("name", "Chuyên môn", "maxScore", 10, "weight", 30, "order", 3),
                Map.of("name", "Sản phẩm", "maxScore", 10, "weight", 40, "order", 4)));
        String idemId = "idem-s4-" + System.nanoTime();
        JsonNode saved1 = okWithReqId(idemId, "TRACKING_CRITERIA_SAVE", clerk.token(), criteriaPayload);
        JsonNode saved2 = okWithReqId(idemId, "TRACKING_CRITERIA_SAVE", clerk.token(), criteriaPayload);
        JsonNode saved3 = ok("TRACKING_CRITERIA_SAVE", clerk.token(), criteriaPayload);
        assertThat(saved1.size()).isEqualTo(4);
        assertThat(saved2.size()).isEqualTo(4);
        assertThat(saved3.size()).isEqualTo(4);

        JsonNode listed = ok("TRACKING_CRITERIA_LIST", clerk.token(), Map.of("roundId", rd.roundId()));
        assertThat(listed.size()).isEqualTo(4);
    }

    protected record PracticingSetup(long roundId, long dossierId, Session unitRep, Session manager, Session instructor) {}

    protected PracticingSetup createPracticingDossierWithOutline(String tag, Session clerk, Session pdt, Session deputyPdt,
                                                                 Session ctsv, Session deputyCtsv, Session deputyHead,
                                                                 Session head, Session gv, Session office, Session student) throws Exception {
        var rd = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, tag);
        advanceDossierToLetterIssued(rd.dossierId(), clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office);
        ok("WF_DOSSIER_INTAKE", clerk.token(), Map.of("dossierId", rd.dossierId()));
        Session unitRep = loginUnitRep(rd.orgId());
        JsonNode contacts = ok("WF_UNIT_CONTACTS", unitRep.token(), Map.of("dossierId", rd.dossierId()));
        long managerId = contacts.get(0).path("accountId").asLong();
        long instructorId = contacts.get(0).path("accountId").asLong();
        String managerUser = "demo_quanlytt";
        String instructorUser = "demo_huongdan";
        for (JsonNode c : contacts) {
            if ("NGUOI_QUAN_LY_THUC_TAP".equals(c.path("role").asText())) {
                managerId = c.path("accountId").asLong();
                long mId = managerId;
                managerUser = store().listManagedAccounts().stream().filter(a -> a.id() == mId)
                        .map(WorkflowStore.ManagedAccount::username).findFirst().orElse("demo_quanlytt");
            }
            if ("NGUOI_HUONG_DAN".equals(c.path("role").asText())) {
                instructorId = c.path("accountId").asLong();
                long iId = instructorId;
                instructorUser = store().listManagedAccounts().stream().filter(a -> a.id() == iId)
                        .map(WorkflowStore.ManagedAccount::username).findFirst().orElse("demo_huongdan");
            }
        }
        Session manager = login(managerUser, "Demo@12345");
        Session instructor = login(instructorUser, "Demo@12345");
        ok("WF_DOSSIER_UNIT_DECISION", unitRep.token(), Map.of(
                "dossierId", rd.dossierId(), "accepted", true, "reason", "Tiếp nhận thực tập",
                "managerAccountId", managerId, "instructorAccountId", instructorId,
                "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(60).toString(),
                "location", "Phòng kỹ thuật", "rules", "Tuân thủ nội quy"));
        JsonNode outline = ok("DOC_CREATE", student.token(), Map.of("dossierId", rd.dossierId(), "draft", Map.of(
                "type", "DE_CUONG", "title", "Đề cương " + tag, "objectives", "Mục tiêu",
                "content", "Nội dung", "expectedResults", "Sản phẩm", "recipient", "")));
        int rev = outline.path("revision").asInt();
        ok("DOC_SUBMIT", student.token(), Map.of("dossierId", rd.dossierId(), "type", "DE_CUONG", "revision", rev, "detail", ""));
        for (Session signer : List.of(student, ctsv, instructor)) {
            ok("DOC_SIGN", signer.token(), Map.of("dossierId", rd.dossierId(), "type", "DE_CUONG", "revision", rev, "detail", ""));
        }
        return new PracticingSetup(rd.roundId(), rd.dossierId(), unitRep, manager, instructor);
    }

    protected Session createUnassignedUnitRole(Session admin, long unitId, String role) throws Exception {
        long suffix = System.nanoTime() % 100_000;
        String user = "unassigned_" + role.toLowerCase() + "_" + suffix;
        ok("ACCOUNT_CREATE", admin.token(), Map.of(
                "username", user, "password", "ContractPass1", "fullName", "Chưa phân công " + role,
                "email", user + "@example.invalid", "role", role, "internshipUnitId", unitId));
        return login(user, "ContractPass1");
    }

    @Test
    void phase5Step5SchedulesViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        // Out-of-order: cannot create schedule on a CHO_DUYET dossier
        var early = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S5-EARLY");
        fail("TRACKING_SCHEDULE_CREATE", gv.token(), Map.of(
                "dossierId", early.dossierId(), "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(7).toString(), "task", "Nhảy cóc", "status", "DANG_THUC_HIEN"));

        var setup = createPracticingDossierWithOutline("P5-S5", clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office, student);

        // Wrong role (student) rejected
        fail("TRACKING_SCHEDULE_CREATE", student.token(), Map.of(
                "dossierId", setup.dossierId(), "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(7).toString(), "task", "SV tự tạo", "status", "DANG_THUC_HIEN"));

        // Same role (NGUOI_QUAN_LY_THUC_TAP) NOT assigned to this dossier must be rejected
        Session unassignedManager = createUnassignedUnitRole(admin, 1L, "NGUOI_QUAN_LY_THUC_TAP");
        fail("TRACKING_SCHEDULE_CREATE", unassignedManager.token(), Map.of(
                "dossierId", setup.dossierId(), "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(7).toString(), "task", "Không được phân công", "status", "DANG_THUC_HIEN"));

        // Manager creates schedule with idempotency check -> replay does NOT create a duplicate row
        var createPayload = Map.of(
                "dossierId", setup.dossierId(),
                "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(14).toString(),
                "task", "Xây dựng module socket Phase 5",
                "expectedDeliverable", "Mã nguồn và bộ test",
                "status", "DANG_THUC_HIEN");
        String idemCreate = "idem-s5-create-" + System.nanoTime();
        JsonNode created1 = okWithReqId(idemCreate, "TRACKING_SCHEDULE_CREATE", setup.manager().token(), createPayload);
        JsonNode created2 = okWithReqId(idemCreate, "TRACKING_SCHEDULE_CREATE", setup.manager().token(), createPayload);
        long scheduleId = created1.path("id").asLong();
        assertThat(scheduleId).isPositive();
        assertThat(created2.path("id").asLong()).isEqualTo(scheduleId);
        assertThat(ok("TRACKING_SCHEDULES_LIST", setup.manager().token(), Map.of("dossierId", setup.dossierId())).size()).isEqualTo(1);

        // Unassigned manager cannot update schedule
        fail("TRACKING_SCHEDULE_UPDATE", unassignedManager.token(), Map.of(
                "scheduleId", scheduleId, "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(14).toString(),
                "task", "Xây dựng module socket Phase 5", "expectedDeliverable", "Mã nguồn và bộ test",
                "status", "HOAN_THANH"));

        // Assigned manager updates to HOAN_THANH
        JsonNode completed = ok("TRACKING_SCHEDULE_UPDATE", setup.manager().token(), Map.of(
                "scheduleId", scheduleId,
                "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(14).toString(),
                "task", "Xây dựng module socket Phase 5",
                "expectedDeliverable", "Mã nguồn và bộ test",
                "status", "HOAN_THANH"));
        assertThat(completed.path("status").asText()).isEqualTo("HOAN_THANH");
    }

    @Test
    void phase5Step6LogsAndAttendanceViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");
        Session student = login("demo01", "Demo@12345");
        Session otherStudent = login("demo02", "Demo@12345");

        var setup = createPracticingDossierWithOutline("P5-S6", clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office, student);
        long scheduleId = ok("TRACKING_SCHEDULE_CREATE", setup.manager().token(), Map.of(
                "dossierId", setup.dossierId(),
                "startDate", LocalDate.now().toString(),
                "endDate", LocalDate.now().plusDays(14).toString(),
                "task", "Lập trình & kiểm thử", "expectedDeliverable", "Báo cáo tuần", "status", "DANG_THUC_HIEN"))
                .path("id").asLong();

        // Wrong role: clerk cannot create log
        fail("TRACKING_LOG_CREATE", clerk.token(), Map.of(
                "dossierId", setup.dossierId(), "scheduleId", scheduleId,
                "date", LocalDate.now().toString(), "content", "Sai vai trò", "result", "N/A", "evidence", "file.pdf"));

        // Same role (SINH_VIEN = demo02), DIFFERENT dossier owner, must be rejected
        fail("TRACKING_LOGS_LIST", otherStudent.token(), Map.of("dossierId", setup.dossierId()));
        fail("TRACKING_LOG_CREATE", otherStudent.token(), Map.of(
                "dossierId", setup.dossierId(), "scheduleId", scheduleId,
                "date", LocalDate.now().toString(), "content", "SV khác ghi đè", "result", "N/A", "evidence", "file.pdf"));

        // Student creates log with evidence + idempotent replay & duplicate-day rejection (zero duplicate rows!)
        String evRef = "asset:" + evidence().upload(student.accountId(), "ho-so", setup.dossierId(), "nhat-ky.txt", "SAN_PHAM",
                "Minh chứng nhật ký".getBytes(java.nio.charset.StandardCharsets.UTF_8)).id();
        var logPayload = Map.of(
                "dossierId", setup.dossierId(), "scheduleId", scheduleId,
                "date", LocalDate.now().toString(), "content", "Hoàn thành API socket",
                "result", "Chạy xanh toàn bộ unit test", "evidence", evRef);
        String idemLog = "idem-s6-log-" + System.nanoTime();
        JsonNode created1 = okWithReqId(idemLog, "TRACKING_LOG_CREATE", student.token(), logPayload);
        JsonNode created2 = okWithReqId(idemLog, "TRACKING_LOG_CREATE", student.token(), logPayload);
        long logId = created1.path("id").asLong();
        assertThat(logId).isPositive();
        assertThat(created2.path("id").asLong()).isEqualTo(logId);
        // Second distinct request on the same (scheduleId, date) rejected
        fail("TRACKING_LOG_CREATE", student.token(), logPayload);

        // Other student cannot edit this log; owner can edit before confirmation
        fail("TRACKING_LOG_UPDATE", otherStudent.token(), Map.of(
                "logId", logId, "date", LocalDate.now().toString(), "content", "SV khác sửa", "result", "X", "evidence", evRef));

        // Wrong role (student) & unassigned instructor (same role NGUOI_HUONG_DAN) cannot confirm log
        fail("TRACKING_LOG_CONFIRM", student.token(), Map.of(
                "logId", logId, "attendanceStatus", "CO_MAT", "comment", "Tự xác nhận"));
        Session unassignedInstructor = createUnassignedUnitRole(admin, 1L, "NGUOI_HUONG_DAN");
        fail("TRACKING_LOG_CONFIRM", unassignedInstructor.token(), Map.of(
                "logId", logId, "attendanceStatus", "CO_MAT", "comment", "Không được phân công"));

        // Assigned instructor confirms log with CO_MAT
        JsonNode confirmed = ok("TRACKING_LOG_CONFIRM", setup.instructor().token(), Map.of(
                "logId", logId, "attendanceStatus", "CO_MAT", "comment", "Hoàn thành đúng tiến độ."));
        assertThat(confirmed.path("attendanceStatus").asText()).isEqualTo("CO_MAT");

        // After confirmation, student cannot self-edit the confirmed log
        fail("TRACKING_LOG_UPDATE", student.token(), Map.of(
                "logId", logId, "date", LocalDate.now().toString(), "content", "Sửa sau xác nhận", "result", "X", "evidence", evRef));

        JsonNode view = ok("TRACKING_LOGS_LIST", student.token(), Map.of("dossierId", setup.dossierId()));
        assertThat(view.path("logs").size()).isEqualTo(1);
        assertThat(view.path("attendance").path("presentDays").asInt()).isEqualTo(1);
    }

    @Test
    void phase5Step7EvaluationsViaSocket() throws Exception {
        Session admin = login("demo_admin", "Demo@12345");
        Session clerk = login("demo_giaovu", "Demo@12345");
        Session pdt = login("demo_pdt", "Demo@12345");
        Session deputyPdt = login("demo_phophongpdt", "Demo@12345");
        Session ctsv = login("demo_ctsv", "Demo@12345");
        Session deputyCtsv = login("demo_phophongctsv", "Demo@12345");
        Session deputyHead = login("demo_phokhoa", "Demo@12345");
        Session head = login("demo_truongkhoa", "Demo@12345");
        Session gv = login("demo_gv", "Demo@12345");
        Session office = login("demo_hanhchinh", "Demo@12345");
        Session student = login("demo01", "Demo@12345");

        // Out-of-order: cannot evaluate a CHO_DUYET dossier before DANG_THUC_TAP
        var early = createOpenRoundAndSubmittedDossier(clerk, deputyHead, head, pdt, student, "P5-S7-EARLY");
        fail("TRACKING_COMMENT_SAVE", gv.token(), Map.of(
                "dossierId", early.dossierId(), "generalComment", "Nhảy cóc trước thực tập", "submit", true));

        var setup = createPracticingDossierWithOutline("P5-S7", clerk, pdt, deputyPdt, ctsv, deputyCtsv, deputyHead, head, gv, office, student);
        JsonNode criteria = ok("TRACKING_CRITERIA_SAVE", clerk.token(), Map.of("roundId", setup.roundId(), "criteria", List.of(
                Map.of("name", "Thái độ", "maxScore", 10, "weight", 10, "order", 1),
                Map.of("name", "Kỹ năng", "maxScore", 10, "weight", 20, "order", 2),
                Map.of("name", "Chuyên môn", "maxScore", 10, "weight", 30, "order", 3),
                Map.of("name", "Sản phẩm", "maxScore", 10, "weight", 40, "order", 4))));

        // Wrong role (student / clerk) rejected
        fail("TRACKING_COMMENT_SAVE", student.token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "SV tự nhận xét", "submit", true));
        fail("TRACKING_SCORE_SAVE", clerk.token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "GV tự chấm", "submit", true,
                "scores", List.of(Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", 8, "comment", ""))));

        // Same role (NGUOI_HUONG_DAN) NOT assigned to this dossier must be rejected
        Session unassignedInstructor = createUnassignedUnitRole(admin, 1L, "NGUOI_HUONG_DAN");
        fail("TRACKING_COMMENT_SAVE", unassignedInstructor.token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Không được phân công", "submit", true));
        fail("TRACKING_SCORE_SAVE", unassignedInstructor.token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Không được phân công", "submit", true,
                "scores", List.of(
                        Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", 8, "comment", ""),
                        Map.of("criterionId", criteria.get(1).path("id").asLong(), "score", 7, "comment", ""),
                        Map.of("criterionId", criteria.get(2).path("id").asLong(), "score", 6, "comment", ""),
                        Map.of("criterionId", criteria.get(3).path("id").asLong(), "score", 9, "comment", ""))));

        // Blank score cell MUST be rejected (blank != 0)
        fail("TRACKING_SCORE_SAVE", setup.instructor().token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Thiếu ô điểm", "submit", false,
                "scores", List.of(
                        Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", "", "comment", ""),
                        Map.of("criterionId", criteria.get(1).path("id").asLong(), "score", 7, "comment", ""),
                        Map.of("criterionId", criteria.get(2).path("id").asLong(), "score", 6, "comment", ""),
                        Map.of("criterionId", criteria.get(3).path("id").asLong(), "score", 9, "comment", ""))));

        // Explicit 0 score MUST be accepted as 0 (not blank)
        JsonNode zeroDraft = ok("TRACKING_SCORE_SAVE", setup.instructor().token(), Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Nháp có điểm 0", "submit", false,
                "scores", List.of(
                        Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", 0, "comment", "0 điểm rõ ràng"),
                        Map.of("criterionId", criteria.get(1).path("id").asLong(), "score", 7, "comment", ""),
                        Map.of("criterionId", criteria.get(2).path("id").asLong(), "score", 6, "comment", ""),
                        Map.of("criterionId", criteria.get(3).path("id").asLong(), "score", 9, "comment", ""))));
        assertThat(zeroDraft.path("computedScore").decimalValue()).isEqualByComparingTo("6.80");

        // Submit comment sheet & final score sheet {8, 7, 6, 9} -> 7.60 + idempotency & no-duplicate check
        var commentPayload = Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Thái độ tốt, chuyên cần, chủ động.", "submit", true);
        String idemComment = "idem-s7-comment-" + System.nanoTime();
        JsonNode commentSheet1 = okWithReqId(idemComment, "TRACKING_COMMENT_SAVE", setup.instructor().token(), commentPayload);
        JsonNode commentSheet2 = okWithReqId(idemComment, "TRACKING_COMMENT_SAVE", setup.instructor().token(), commentPayload);
        assertThat(commentSheet1.path("status").asText()).isEqualTo("DA_NOP");
        assertThat(commentSheet2.path("id").asLong()).isEqualTo(commentSheet1.path("id").asLong());

        var scorePayload = Map.of(
                "dossierId", setup.dossierId(), "generalComment", "Đạt chuyên môn.", "submit", true,
                "scores", List.of(
                        Map.of("criterionId", criteria.get(0).path("id").asLong(), "score", 8, "comment", "Tốt"),
                        Map.of("criterionId", criteria.get(1).path("id").asLong(), "score", 7, "comment", "Khá"),
                        Map.of("criterionId", criteria.get(2).path("id").asLong(), "score", 6, "comment", "Đạt"),
                        Map.of("criterionId", criteria.get(3).path("id").asLong(), "score", 9, "comment", "Xuất sắc")));
        String idemScore = "idem-s7-score-" + System.nanoTime();
        JsonNode scoreSheet1 = okWithReqId(idemScore, "TRACKING_SCORE_SAVE", setup.instructor().token(), scorePayload);
        JsonNode scoreSheet2 = okWithReqId(idemScore, "TRACKING_SCORE_SAVE", setup.instructor().token(), scorePayload);
        assertThat(scoreSheet1.path("status").asText()).isEqualTo("DA_NOP");
        assertThat(scoreSheet1.path("computedScore").decimalValue()).isEqualByComparingTo("7.60");
        assertThat(scoreSheet2.path("id").asLong()).isEqualTo(scoreSheet1.path("id").asLong());

        JsonNode bundle = ok("TRACKING_EVALUATIONS_GET", setup.instructor().token(), Map.of("dossierId", setup.dossierId()));
        assertThat(bundle.path("commentSheets").size()).isEqualTo(1);
        assertThat(bundle.path("scoreSheets").size()).isEqualTo(1);
    }
}
