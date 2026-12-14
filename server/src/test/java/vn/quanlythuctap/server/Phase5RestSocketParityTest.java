package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.controller.WorkflowApiController;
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
import vn.quanlythuctap.server.socket.ClientSessionManager;
import vn.quanlythuctap.server.socket.LoginRateLimiter;
import vn.quanlythuctap.server.socket.RequestDispatcher;
import vn.quanlythuctap.server.socket.SocketEventListener;
import vn.quanlythuctap.server.theodoi.TrackingApiController;
import vn.quanlythuctap.server.theodoi.TrackingConfig;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Direct REST-controller vs Socket-dispatcher authorization & validation parity tests for Phase 5.
 * Verifies that for identical inputs and roles, REST (@RestController) and Socket (RequestDispatcher + Phase5SocketPolicy)
 * allow or reject identically.
 */
class Phase5RestSocketParityTest {

    @FunctionalInterface
    interface RestCall {
        void run() throws Exception;
    }

    private DemoStore store;
    private TrackingStore tracking;
    private InternshipController sessions;
    private WorkflowApiController workflowRest;
    private TrackingApiController trackingRest;
    private RequestDispatcher dispatcher;
    private WorkflowEvidence evidence;

    @BeforeEach
    void setUp() {
        var catalog = new DemoAcademicCatalogStore();
        store = new DemoStore(catalog);
        var classes = new DemoCourseClassStore(catalog, store);
        var roster = new DemoClassRosterStore(classes, store);
        tracking = TrackingConfig.create("demo", store, null, null, null);
        var process = new WorkflowProcessService(store, store.documents(), tracking);
        var extensions = new WorkflowExtensions(store, process);
        evidence = new WorkflowEvidence(store, process);
        sessions = new InternshipController(store);
        workflowRest = new WorkflowApiController(store, sessions, null);
        trackingRest = new TrackingApiController(tracking, sessions);
        var docs = new DocumentService(store, store.documents());
        var grades = new GradeService(store, new GradeRepository(new ObjectMapper(), null, null, null));
        dispatcher = new RequestDispatcher(sessions, docs, grades, new ClientSessionManager(),
                SocketEventListener.NOOP, new LoginRateLimiter(200, 60_000, 60_000))
                .withAcademicStores(catalog, classes, roster)
                .withWorkflowServices(store, process, extensions, evidence, tracking);
    }

    private Session login(String username) throws Exception {
        Response r = dispatcher.dispatch("parity", "127.0.0.1",
                Request.of("LOGIN", "", Map.of("username", username, "password", "Demo@12345")));
        assertThat(r.success()).isTrue();
        return ProtocolEnvelope.mapper().treeToValue(r.payload(), Session.class);
    }

    private static String bearer(Session s) {
        return "Bearer " + s.token();
    }

    private boolean restAllowed(RestCall call) {
        try {
            call.run();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean socketAllowed(String action, Session actor, Object payload) {
        return dispatcher.dispatch("parity", "127.0.0.1", Request.of(action, actor.token(), payload)).success();
    }

    private void assertParity(String desc, boolean expectedAllowed, RestCall restCall,
                              String socketAction, Session actor, Object socketPayload) {
        boolean restOk = restAllowed(restCall);
        boolean sockOk = socketAllowed(socketAction, actor, socketPayload);
        assertThat(restOk).as("REST %s", desc).isEqualTo(expectedAllowed);
        assertThat(sockOk).as("Socket %s", desc).isEqualTo(expectedAllowed);
    }

    @Test
    void step21AdvisorParity() throws Exception {
        Session clerk = login("demo_giaovu");
        Session student = login("demo01");
        Session office = login("demo_hanhchinh");
        Session gv = login("demo_gv");
        Session unitRep = login("demo_donvi");

        // List advisors parity: office & unitRep denied, student & clerk allowed
        assertParity("advisors denied for HANH_CHINH", false,
                () -> workflowRest.advisors(bearer(office)), "WF_ADVISORS", office, Map.of());
        assertParity("advisors denied for DON_VI_THUC_TAP", false,
                () -> workflowRest.advisors(bearer(unitRep)), "WF_ADVISORS", unitRep, Map.of());
        assertParity("advisors allowed for SINH_VIEN", true,
                () -> workflowRest.advisors(bearer(student)), "WF_ADVISORS", student, Map.of());
        assertParity("advisors allowed for GIAO_VU", true,
                () -> workflowRest.advisors(bearer(clerk)), "WF_ADVISORS", clerk, Map.of());

        // Create a submitted dossier in round 1
        store.submit(student.accountId(), 1L, 1L, "TTS Java", "Hồ sơ parity 2.1");
        long dossierId = store.listWorkflowDossiers(student.accountId()).get(0).id();

        // Assign advisor denied for student & invalid advisorId <= 0
        assertParity("assignAdvisor denied for SINH_VIEN", false,
                () -> workflowRest.assignAdvisor(bearer(student), dossierId, new WorkflowApiController.AdvisorRequest(gv.accountId())),
                "WF_DOSSIER_ASSIGN_ADVISOR", student, Map.of("dossierId", dossierId, "advisorAccountId", gv.accountId()));
        assertParity("assignAdvisor denied for advisorAccountId=0", false,
                () -> workflowRest.assignAdvisor(bearer(clerk), dossierId, new WorkflowApiController.AdvisorRequest(0)),
                "WF_DOSSIER_ASSIGN_ADVISOR", clerk, Map.of("dossierId", dossierId, "advisorAccountId", 0));
        assertParity("assignAdvisor denied for non-GVHD target", false,
                () -> workflowRest.assignAdvisor(bearer(clerk), dossierId, new WorkflowApiController.AdvisorRequest(student.accountId())),
                "WF_DOSSIER_ASSIGN_ADVISOR", clerk, Map.of("dossierId", dossierId, "advisorAccountId", student.accountId()));

        // Valid assignAdvisor allowed on both channels
        assertParity("assignAdvisor allowed for GIAO_VU", true,
                () -> workflowRest.assignAdvisor(bearer(clerk), dossierId, new WorkflowApiController.AdvisorRequest(gv.accountId())),
                "WF_DOSSIER_ASSIGN_ADVISOR", clerk, Map.of("dossierId", dossierId, "advisorAccountId", gv.accountId()));
    }

    private long createLetterIssuedDossier(long studentId) throws Exception {
        long id = vn.quanlythuctap.server.model.DemoWorkflowScenario.approve(store, studentId, 11L);
        vn.quanlythuctap.server.model.DemoWorkflowScenario.issue(store, id);
        return id;
    }

    @Test
    void step22IntakeParity() throws Exception {
        Session clerk = login("demo_giaovu");
        Session pdt = login("demo_pdt");
        Session head = login("demo_truongkhoa");
        Session student = login("demo01");

        // Dossier 1 for REST, Dossier 2 for Socket (both in CHO_TIEP_NHAN + DA_PHAT_HANH)
        long restDossier = createLetterIssuedDossier(1L);
        long sockDossier = createLetterIssuedDossier(3L);

        // Wrong roles rejected on both
        assertParity("intake denied for NHAN_VIEN_DAO_TAO", false,
                () -> workflowRest.receiveDossier(bearer(pdt), restDossier),
                "WF_DOSSIER_INTAKE", pdt, Map.of("dossierId", sockDossier));
        assertParity("intake denied for TRUONG_KHOA", false,
                () -> workflowRest.receiveDossier(bearer(head), restDossier),
                "WF_DOSSIER_INTAKE", head, Map.of("dossierId", sockDossier));
        assertParity("intake denied for SINH_VIEN", false,
                () -> workflowRest.receiveDossier(bearer(student), restDossier),
                "WF_DOSSIER_INTAKE", student, Map.of("dossierId", sockDossier));

        // Valid GIAO_VU allowed identically on both REST and Socket
        assertThat(restAllowed(() -> workflowRest.receiveDossier(bearer(clerk), restDossier))).isTrue();
        assertThat(socketAllowed("WF_DOSSIER_INTAKE", clerk, Map.of("dossierId", sockDossier))).isTrue();
    }

    @Test
    void step23UnitDecisionParity() throws Exception {
        Session clerk = login("demo_giaovu");
        Session student = login("demo01");
        Session unitRep = login("demo_donvi");
        Session manager = login("demo_quanlytt");
        Session instructor = login("demo_huongdan");

        long restDossier = createLetterIssuedDossier(1L);
        long sockDossier = createLetterIssuedDossier(3L);
        store.receiveDossier(clerk.accountId(), restDossier);
        store.receiveDossier(clerk.accountId(), sockDossier);

        // unit-contacts parity
        assertParity("unitContacts denied for SINH_VIEN", false,
                () -> workflowRest.unitContacts(bearer(student), restDossier),
                "WF_UNIT_CONTACTS", student, Map.of("dossierId", sockDossier));
        assertParity("unitContacts allowed for DON_VI_THUC_TAP", true,
                () -> workflowRest.unitContacts(bearer(unitRep), restDossier),
                "WF_UNIT_CONTACTS", unitRep, Map.of("dossierId", sockDossier));

        // unit-decision denied for wrong role, missing reject reason, missing location/rules
        assertParity("unitDecision denied for GIAO_VU", false,
                () -> workflowRest.decideByHostUnit(bearer(clerk), restDossier,
                        new WorkflowApiController.HostDecisionRequest(false, "Sai vai trò", null, null, null, null, null, null)),
                "WF_DOSSIER_UNIT_DECISION", clerk, Map.of("dossierId", sockDossier, "accepted", false, "reason", "Sai vai trò"));
        assertParity("unitDecision denied when reject without reason", false,
                () -> workflowRest.decideByHostUnit(bearer(unitRep), restDossier,
                        new WorkflowApiController.HostDecisionRequest(false, "", null, null, null, null, null, null)),
                "WF_DOSSIER_UNIT_DECISION", unitRep, Map.of("dossierId", sockDossier, "accepted", false, "reason", ""));
        assertParity("unitDecision denied when accept without location", false,
                () -> workflowRest.decideByHostUnit(bearer(unitRep), restDossier,
                        new WorkflowApiController.HostDecisionRequest(true, "OK", manager.accountId(), instructor.accountId(),
                                LocalDate.now(), LocalDate.now().plusDays(30), "", "Nội quy")),
                "WF_DOSSIER_UNIT_DECISION", unitRep, Map.of("dossierId", sockDossier, "accepted", true, "reason", "OK",
                        "managerAccountId", manager.accountId(), "instructorAccountId", instructor.accountId(),
                        "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(30).toString(),
                        "location", "", "rules", "Nội quy"));

        // Valid accept succeeds identically on both channels
        assertThat(restAllowed(() -> workflowRest.decideByHostUnit(bearer(unitRep), restDossier,
                new WorkflowApiController.HostDecisionRequest(true, "Tiếp nhận", manager.accountId(), instructor.accountId(),
                        LocalDate.now(), LocalDate.now().plusDays(60), "Tầng 5", "Tuân thủ nội quy")))).isTrue();
        assertThat(socketAllowed("WF_DOSSIER_UNIT_DECISION", unitRep, Map.of(
                "dossierId", sockDossier, "accepted", true, "reason", "Tiếp nhận",
                "managerAccountId", manager.accountId(), "instructorAccountId", instructor.accountId(),
                "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(60).toString(),
                "location", "Tầng 5", "rules", "Tuân thủ nội quy"))).isTrue();
    }

    @Test
    void step24CriteriaParity() throws Exception {
        Session clerk = login("demo_giaovu");
        Session student = login("demo01");
        Session instructor = login("demo_huongdan");

        // List criteria allowed for authenticated users on both channels
        assertParity("criteria list allowed for SINH_VIEN", true,
                () -> trackingRest.criteria(bearer(student), 1L),
                "TRACKING_CRITERIA_LIST", student, Map.of("roundId", 1L));

        var validDrafts = List.of(
                new TrackingStore.RubricCriterionDraft("Thái độ", new java.math.BigDecimal("10"), new java.math.BigDecimal("10"), 1),
                new TrackingStore.RubricCriterionDraft("Kỹ năng", new java.math.BigDecimal("10"), new java.math.BigDecimal("20"), 2),
                new TrackingStore.RubricCriterionDraft("Chuyên môn", new java.math.BigDecimal("10"), new java.math.BigDecimal("30"), 3),
                new TrackingStore.RubricCriterionDraft("Sản phẩm", new java.math.BigDecimal("10"), new java.math.BigDecimal("40"), 4));
        var validPayload = Map.of("roundId", 1L, "criteria", List.of(
                Map.of("name", "Thái độ", "maxScore", 10, "weight", 10, "order", 1),
                Map.of("name", "Kỹ năng", "maxScore", 10, "weight", 20, "order", 2),
                Map.of("name", "Chuyên môn", "maxScore", 10, "weight", 30, "order", 3),
                Map.of("name", "Sản phẩm", "maxScore", 10, "weight", 40, "order", 4)));

        // Wrong roles denied identically
        assertParity("saveCriteria denied for SINH_VIEN", false,
                () -> trackingRest.saveCriteria(bearer(student), 1L, new TrackingApiController.CriteriaSaveRequest(validDrafts)),
                "TRACKING_CRITERIA_SAVE", student, validPayload);
        assertParity("saveCriteria denied for NGUOI_HUONG_DAN", false,
                () -> trackingRest.saveCriteria(bearer(instructor), 1L, new TrackingApiController.CriteriaSaveRequest(validDrafts)),
                "TRACKING_CRITERIA_SAVE", instructor, validPayload);

        // Weight != 100 denied identically
        var badDrafts = List.of(
                new TrackingStore.RubricCriterionDraft("TC1", new java.math.BigDecimal("10"), new java.math.BigDecimal("50"), 1),
                new TrackingStore.RubricCriterionDraft("TC2", new java.math.BigDecimal("10"), new java.math.BigDecimal("40"), 2));
        var badPayload = Map.of("roundId", 1L, "criteria", List.of(
                Map.of("name", "TC1", "maxScore", 10, "weight", 50, "order", 1),
                Map.of("name", "TC2", "maxScore", 10, "weight", 40, "order", 2)));
        assertParity("saveCriteria denied when weight != 100%", false,
                () -> trackingRest.saveCriteria(bearer(clerk), 1L, new TrackingApiController.CriteriaSaveRequest(badDrafts)),
                "TRACKING_CRITERIA_SAVE", clerk, badPayload);

        // Valid 100% weight allowed identically
        assertParity("saveCriteria allowed for GIAO_VU with 100%", true,
                () -> trackingRest.saveCriteria(bearer(clerk), 1L, new TrackingApiController.CriteriaSaveRequest(validDrafts)),
                "TRACKING_CRITERIA_SAVE", clerk, validPayload);
    }

    private long createPracticingWithOutline(long studentId) throws Exception {
        long id = vn.quanlythuctap.server.model.DemoWorkflowScenario.practicing(store, studentId, 11L);
        vn.quanlythuctap.server.model.DemoWorkflowScenario.outline(store, id, studentId);
        return id;
    }

    @Test
    void step25SchedulesParity() throws Exception {
        Session student = login("demo01");
        Session otherStudent = login("demo03");
        Session manager = login("demo_quanlytt");
        long dossierId = createPracticingWithOutline(1L);

        // Wrong role & other student denied identically
        assertParity("schedules list denied for other SINH_VIEN", false,
                () -> trackingRest.schedules(bearer(otherStudent), dossierId),
                "TRACKING_SCHEDULES_LIST", otherStudent, Map.of("dossierId", dossierId));
        assertParity("createSchedule denied for SINH_VIEN", false,
                () -> trackingRest.createSchedule(bearer(student), dossierId,
                        new TrackingApiController.ScheduleRequest(LocalDate.now(), LocalDate.now().plusDays(5), "SV tạo", "SP", "DANG_THUC_HIEN")),
                "TRACKING_SCHEDULE_CREATE", student, Map.of("dossierId", dossierId, "startDate", LocalDate.now().toString(),
                        "endDate", LocalDate.now().plusDays(5).toString(), "task", "SV tạo", "expectedDeliverable", "SP", "status", "DANG_THUC_HIEN"));
        // Inverted dates denied identically
        assertParity("createSchedule denied for endDate < startDate", false,
                () -> trackingRest.createSchedule(bearer(manager), dossierId,
                        new TrackingApiController.ScheduleRequest(LocalDate.now().plusDays(5), LocalDate.now(), "Ngày ngược", "SP", "DANG_THUC_HIEN")),
                "TRACKING_SCHEDULE_CREATE", manager, Map.of("dossierId", dossierId, "startDate", LocalDate.now().plusDays(5).toString(),
                        "endDate", LocalDate.now().toString(), "task", "Ngày ngược", "expectedDeliverable", "SP", "status", "DANG_THUC_HIEN"));

        // Valid create & update allowed on both channels
        var restSched = trackingRest.createSchedule(bearer(manager), dossierId,
                new TrackingApiController.ScheduleRequest(LocalDate.now(), LocalDate.now().plusDays(7), "Nhiệm vụ REST", "SP", "DANG_THUC_HIEN"));
        var sockResp = dispatcher.dispatch("parity", "127.0.0.1", Request.of("TRACKING_SCHEDULE_CREATE", manager.token(),
                Map.of("dossierId", dossierId, "startDate", LocalDate.now().toString(), "endDate", LocalDate.now().plusDays(7).toString(),
                        "task", "Nhiệm vụ Socket", "expectedDeliverable", "SP", "status", "DANG_THUC_HIEN")));
        assertThat(restSched.id()).isPositive();
        assertThat(sockResp.success()).isTrue();
        long sockSchedId = sockResp.payload().path("id").asLong();

        assertParity("updateSchedule denied for SINH_VIEN", false,
                () -> trackingRest.updateSchedule(bearer(student), restSched.id(),
                        new TrackingApiController.ScheduleRequest(LocalDate.now(), LocalDate.now().plusDays(7), "SV sửa", "SP", "HOAN_THANH")),
                "TRACKING_SCHEDULE_UPDATE", student, Map.of("scheduleId", sockSchedId, "startDate", LocalDate.now().toString(),
                        "endDate", LocalDate.now().plusDays(7).toString(), "task", "SV sửa", "expectedDeliverable", "SP", "status", "HOAN_THANH"));
        assertParity("updateSchedule HOAN_THANH allowed for manager", true,
                () -> trackingRest.updateSchedule(bearer(manager), restSched.id(),
                        new TrackingApiController.ScheduleRequest(LocalDate.now(), LocalDate.now().plusDays(7), "Nhiệm vụ REST", "SP", "HOAN_THANH")),
                "TRACKING_SCHEDULE_UPDATE", manager, Map.of("scheduleId", sockSchedId, "startDate", LocalDate.now().toString(),
                        "endDate", LocalDate.now().plusDays(7).toString(), "task", "Nhiệm vụ Socket", "expectedDeliverable", "SP", "status", "HOAN_THANH"));
    }

    @Test
    void step26LogsParity() throws Exception {
        Session student = login("demo01");
        Session otherStudent = login("demo03");
        Session manager = login("demo_quanlytt");
        Session instructor = login("demo_huongdan");
        long dossierId = createPracticingWithOutline(1L);
        long schedId = tracking.createSchedule(manager.accountId(), dossierId,
                new TrackingStore.ScheduleDraft(LocalDate.now(), LocalDate.now().plusDays(10), "Nhiệm vụ 1", "SP", "DANG_THUC_HIEN")).id();

        // Wrong role & other student denied identically
        assertParity("createLog denied for NGUOI_HUONG_DAN", false,
                () -> trackingRest.createLog(bearer(instructor), dossierId,
                        new TrackingApiController.LogRequest(schedId, LocalDate.now(), "HD ghi", "OK", null, null, "ev")),
                "TRACKING_LOG_CREATE", instructor, Map.of("dossierId", dossierId, "scheduleId", schedId,
                        "date", LocalDate.now().toString(), "content", "HD ghi", "result", "OK", "evidence", "ev"));
        assertParity("createLog denied for other SINH_VIEN", false,
                () -> trackingRest.createLog(bearer(otherStudent), dossierId,
                        new TrackingApiController.LogRequest(schedId, LocalDate.now(), "SV khác", "OK", null, null, "ev")),
                "TRACKING_LOG_CREATE", otherStudent, Map.of("dossierId", dossierId, "scheduleId", schedId,
                        "date", LocalDate.now().toString(), "content", "SV khác", "result", "OK", "evidence", "ev"));

        // Valid create on two distinct dates (REST day 0, Socket day +1)
        var restLog = trackingRest.createLog(bearer(student), dossierId,
                new TrackingApiController.LogRequest(schedId, LocalDate.now(), "Ngày 1 REST", "OK", null, null, "ev1"));
        var sockLogResp = dispatcher.dispatch("parity", "127.0.0.1", Request.of("TRACKING_LOG_CREATE", student.token(),
                Map.of("dossierId", dossierId, "scheduleId", schedId, "date", LocalDate.now().plusDays(1).toString(),
                        "content", "Ngày 2 Socket", "result", "OK", "evidence", "ev2")));
        assertThat(restLog.id()).isPositive();
        assertThat(sockLogResp.success()).isTrue();
        long sockLogId = sockLogResp.payload().path("id").asLong();

        // Confirm log: student denied, instructor allowed on both channels
        assertParity("confirmLog denied for SINH_VIEN", false,
                () -> trackingRest.confirmLog(bearer(student), restLog.id(), new TrackingApiController.LogConfirmRequest("CO_MAT", "Tự chấm")),
                "TRACKING_LOG_CONFIRM", student, Map.of("logId", sockLogId, "attendanceStatus", "CO_MAT", "comment", "Tự chấm"));
        assertParity("confirmLog allowed for NGUOI_HUONG_DAN", true,
                () -> trackingRest.confirmLog(bearer(instructor), restLog.id(), new TrackingApiController.LogConfirmRequest("CO_MAT", "Tốt")),
                "TRACKING_LOG_CONFIRM", instructor, Map.of("logId", sockLogId, "attendanceStatus", "CO_MAT", "comment", "Tốt"));
    }

    @Test
    void step27EvaluationsParity() throws Exception {
        Session student = login("demo01");
        Session otherStudent = login("demo03");
        Session clerk = login("demo_giaovu");
        Session instructor = login("demo_huongdan");
        long dossierId = createPracticingWithOutline(1L);
        var criteria = tracking.saveRubricCriteria(clerk.accountId(), 1L, List.of(
                new TrackingStore.RubricCriterionDraft("TC1", new java.math.BigDecimal("10"), new java.math.BigDecimal("10"), 1),
                new TrackingStore.RubricCriterionDraft("TC2", new java.math.BigDecimal("10"), new java.math.BigDecimal("20"), 2),
                new TrackingStore.RubricCriterionDraft("TC3", new java.math.BigDecimal("10"), new java.math.BigDecimal("30"), 3),
                new TrackingStore.RubricCriterionDraft("TC4", new java.math.BigDecimal("10"), new java.math.BigDecimal("40"), 4)));

        // View evaluations denied for unrelated student, allowed for owner
        assertParity("evaluations denied for other SINH_VIEN", false,
                () -> trackingRest.evaluations(bearer(otherStudent), dossierId),
                "TRACKING_EVALUATIONS_GET", otherStudent, Map.of("dossierId", dossierId));
        assertParity("evaluations allowed for owner SINH_VIEN", true,
                () -> trackingRest.evaluations(bearer(student), dossierId),
                "TRACKING_EVALUATIONS_GET", student, Map.of("dossierId", dossierId));

        // Comment sheet: student & blank comment denied; instructor allowed
        assertParity("saveComment denied for SINH_VIEN", false,
                () -> trackingRest.saveComment(bearer(student), dossierId, new TrackingApiController.CommentSheetRequest("SV tự nhận xét", true)),
                "TRACKING_COMMENT_SAVE", student, Map.of("dossierId", dossierId, "generalComment", "SV tự nhận xét", "submit", true));
        assertParity("saveComment denied for blank comment", false,
                () -> trackingRest.saveComment(bearer(instructor), dossierId, new TrackingApiController.CommentSheetRequest("   ", true)),
                "TRACKING_COMMENT_SAVE", instructor, Map.of("dossierId", dossierId, "generalComment", "   ", "submit", true));
        assertParity("saveComment allowed for NGUOI_HUONG_DAN", true,
                () -> trackingRest.saveComment(bearer(instructor), dossierId, new TrackingApiController.CommentSheetRequest("Tốt", true)),
                "TRACKING_COMMENT_SAVE", instructor, Map.of("dossierId", dossierId, "generalComment", "Tốt", "submit", true));

        // Score sheet: blank/null cell rejected identically (blank != 0), explicit 0 accepted identically
        var nullScoreRest = List.of(
                new TrackingStore.ScoreLineDraft(criteria.get(0).id(), null, ""),
                new TrackingStore.ScoreLineDraft(criteria.get(1).id(), new java.math.BigDecimal("7"), ""),
                new TrackingStore.ScoreLineDraft(criteria.get(2).id(), new java.math.BigDecimal("6"), ""),
                new TrackingStore.ScoreLineDraft(criteria.get(3).id(), new java.math.BigDecimal("9"), ""));
        var blankScoreSock = Map.of("dossierId", dossierId, "generalComment", "Blank", "submit", false, "scores", List.of(
                Map.of("criterionId", criteria.get(0).id(), "score", "", "comment", ""),
                Map.of("criterionId", criteria.get(1).id(), "score", 7, "comment", ""),
                Map.of("criterionId", criteria.get(2).id(), "score", 6, "comment", ""),
                Map.of("criterionId", criteria.get(3).id(), "score", 9, "comment", "")));
        assertParity("saveScore denied for blank/null score cell", false,
                () -> trackingRest.saveScore(bearer(instructor), dossierId, new TrackingApiController.ScoreSheetRequest("Blank", false, nullScoreRest)),
                "TRACKING_SCORE_SAVE", instructor, blankScoreSock);

        var zeroScoreRest = List.of(
                new TrackingStore.ScoreLineDraft(criteria.get(0).id(), java.math.BigDecimal.ZERO, "0 điểm"),
                new TrackingStore.ScoreLineDraft(criteria.get(1).id(), new java.math.BigDecimal("7"), ""),
                new TrackingStore.ScoreLineDraft(criteria.get(2).id(), new java.math.BigDecimal("6"), ""),
                new TrackingStore.ScoreLineDraft(criteria.get(3).id(), new java.math.BigDecimal("9"), ""));
        var zeroScoreSock = Map.of("dossierId", dossierId, "generalComment", "Có điểm 0", "submit", false, "scores", List.of(
                Map.of("criterionId", criteria.get(0).id(), "score", 0, "comment", "0 điểm"),
                Map.of("criterionId", criteria.get(1).id(), "score", 7, "comment", ""),
                Map.of("criterionId", criteria.get(2).id(), "score", 6, "comment", ""),
                Map.of("criterionId", criteria.get(3).id(), "score", 9, "comment", "")));
        assertParity("saveScore allowed for explicit 0 score", true,
                () -> trackingRest.saveScore(bearer(instructor), dossierId, new TrackingApiController.ScoreSheetRequest("Có điểm 0", false, zeroScoreRest)),
                "TRACKING_SCORE_SAVE", instructor, zeroScoreSock);
    }
}
