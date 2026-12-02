package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Round;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.*;
import vn.quanlythuctap.server.model.CourseGradeService;

@RestController
@RequestMapping("/api")
public final class WorkflowApiController {
    public record RoundStatusRequest(String status) {}
    public record EligibilityRequest(long studentId, boolean eligible, String reason, List<CriterionDraft> criteria) {}
    public record DossierRequest(long roundId, Long organisationId, String position, String description) {}
    public record AdvisorRequest(long advisorAccountId) {}
    public record OrganisationRequest(long organisationId) {}
    public record DecisionRequest(boolean approve, String reason) {}
    public record ApiMessage(String message) {}
    public record StudentGradeView(String semester, String schoolYear, String roundName, String classCode,
                                   java.math.BigDecimal score, String conclusion, String comments,
                                   LocalDateTime publishedAt,
                                   List<CourseGradeService.ComponentScore> components,
                                   String attendanceStatus, String absenceReason) {
        public StudentGradeView { components = components == null ? List.of() : List.copyOf(components); }
    }

    private final WorkflowStore store;
    private final InternshipController sessions;
    private final CourseGradeService courseGrades;

    public WorkflowApiController(WorkflowStore store, InternshipController sessions, CourseGradeService courseGrades) {
        this.store = store;
        this.sessions = sessions;
        this.courseGrades = courseGrades;
    }

    @GetMapping("/rounds")
    public List<PlanRound> rounds(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        List<PlanRound> rounds = store.listPlanRounds(accountId(session));
        if (!session.student()) return rounds;
        var eligibleRoundIds = new HashSet<Long>();
        for (Round round : store.rounds(accountId(session)))
            if ("DAT".equals(round.eligibility())) eligibleRoundIds.add(round.id());
        LocalDateTime now = LocalDateTime.now();
        return rounds.stream().filter(r -> r.status().equals("MO_DANG_KY")
                && !now.isBefore(r.opensAt()) && !now.isAfter(r.closesAt())
                && eligibleRoundIds.contains(r.id())).toList();
    }

    @PostMapping("/rounds")
    public PlanRound createRound(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @RequestBody RoundDraft draft) throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        validateRound(draft);
        var clean = new RoundDraft(draft.departmentId(), draft.name().trim(), draft.semester().trim(),
                draft.schoolYear().trim(), draft.startDate(), draft.endDate(), draft.opensAt(), draft.closesAt(),
                draft.reportAt(), draft.proposal() == null ? "" : draft.proposal().trim());
        return store.createPlanRound(accountId(session), clean);
    }

    @PutMapping("/rounds/{roundId}/status")
    public PlanRound updateRoundStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long roundId, @RequestBody RoundStatusRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        if (request == null || request.status() == null) throw badRequest("Thiếu trạng thái đợt.");
        switch (request.status()) {
            case "DA_PHE_DUYET", "TU_CHOI" -> requireRole(session, "TRUONG_KHOA", "QUAN_TRI");
            default -> requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        }
        return store.changePlanRoundStatus(accountId(session), roundId, request.status());
    }

    @GetMapping("/students")
    public List<StudentSummary> students(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @RequestParam(defaultValue = "0") long departmentId)
            throws RemoteException, SQLException {
        requireRole(current(authorization), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        return store.listStudents(departmentId);
    }

    @GetMapping("/departments")
    public List<DepartmentSummary> departments(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        requireRole(current(authorization), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        return store.listDepartments();
    }

    @GetMapping("/rounds/{roundId}/eligibility")
    public List<EligibilityResult> eligibility(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                @PathVariable long roundId)
            throws RemoteException, SQLException {
        requireRole(current(authorization), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        return store.listEligibility(roundId);
    }

    @PostMapping("/rounds/{roundId}/eligibility")
    public EligibilityResult saveEligibility(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable long roundId, @RequestBody EligibilityRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        if (request == null || request.studentId() <= 0) throw badRequest("Chọn sinh viên cần xét.");
        if (request.reason() == null || request.reason().isBlank()) throw badRequest("Nhập lý do kết luận.");
        if (request.reason().length() > 10000) throw badRequest("Lý do kết luận tối đa 10.000 ký tự.");
        List<CriterionDraft> criteria = request.criteria() == null ? List.of() : request.criteria();
        if (criteria.isEmpty() || criteria.size() > 25) throw badRequest("Cần nhập từ 1 đến 25 tiêu chí kèm minh chứng.");
        for (CriterionDraft criterion : criteria) {
            if (criterion == null || blank(criterion.name()) || blank(criterion.threshold())
                    || blank(criterion.comparedValue()) || blank(criterion.evidence()))
                throw badRequest("Mỗi tiêu chí cần tên, ngưỡng, kết quả đối chiếu và minh chứng.");
            if (criterion.name().length() > 200 || criterion.threshold().length() > 150
                    || criterion.comparedValue().length() > 150 || criterion.evidence().length() > 20000)
                throw badRequest("Tên tiêu chí tối đa 200, ngưỡng/kết quả 150 và minh chứng 20.000 ký tự.");
        }
        boolean allPassed = criteria.stream().allMatch(CriterionDraft::passed);
        if (request.eligible() != allPassed)
            throw badRequest("Kết luận phải khớp với kết quả các tiêu chí.");
        return store.saveEligibility(accountId(session), roundId,
                new EligibilityDraft(request.studentId(), request.eligible(), request.reason().trim(), criteria));
    }

    @GetMapping("/organisations")
    public List<?> organisations(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        current(authorization);
        return List.of(store.organisations());
    }

    @GetMapping("/advisors")
    public List<UserSummary> advisors(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        requireRole(current(authorization), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        return store.listAdvisors();
    }

    @GetMapping("/dossiers")
    public List<DossierItem> dossiers(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        return store.listWorkflowDossiers(accountId(session));
    }

    @GetMapping("/me/ket-qua")
    public List<StudentGradeView> myPublishedGrades(
            @RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        List<StudentGradeView> result = new java.util.ArrayList<>();
        for (PublishedGrade grade : store.listPublishedGrades(accountId(session)))
            result.add(new StudentGradeView(grade.semester(), grade.schoolYear(), grade.roundName(), "",
                    grade.score(), grade.conclusion(), grade.comments(), grade.publishedAt(), List.of(), "CO_DIEM", ""));
        for (CourseGradeService.StudentResult grade : courseGrades.publishedFor(accountId(session)))
            result.add(new StudentGradeView(grade.semester(), grade.schoolYear(), grade.courseName(),
                    grade.classCode(), grade.score(), "", grade.comments(), grade.publishedAt(),
                    grade.components(), grade.attendanceStatus(), grade.absenceReason()));
        result.sort(java.util.Comparator.comparing(StudentGradeView::publishedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
        return List.copyOf(result);
    }

    @PostMapping("/dossiers")
    public ApiMessage submit(@RequestHeader(value = "Authorization", required = false) String authorization,
                             @RequestBody DossierRequest request)
            throws RemoteException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        if (request == null || request.roundId() <= 0 || blank(request.position()))
            throw badRequest("Chọn đợt và nhập vị trí dự kiến.");
        if (request.position().length() > 200 || (request.description() != null && request.description().length() > 4000))
            throw badRequest("Vị trí tối đa 200 và mô tả tối đa 4.000 ký tự.");
        sessions.submit(session.token(), request.roundId(), request.organisationId() == null ? 0 : request.organisationId(),
                request.position().trim(), request.description() == null ? "" : request.description().trim());
        return new ApiMessage("Đã tiếp nhận hồ sơ.");
    }

    @PostMapping("/dossiers/{dossierId}/advisor")
    public ApiMessage assignAdvisor(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable long dossierId, @RequestBody AdvisorRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        if (request == null || request.advisorAccountId() <= 0) throw badRequest("Chọn giảng viên hướng dẫn.");
        store.assignAdvisor(accountId(session), dossierId, request.advisorAccountId());
        return new ApiMessage("Đã phân công giảng viên hướng dẫn.");
    }

    @PostMapping("/dossiers/{dossierId}/organisation")
    public ApiMessage assignOrganisation(@RequestHeader(value = "Authorization", required = false) String authorization,
                                         @PathVariable long dossierId, @RequestBody OrganisationRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        if (request == null || request.organisationId() <= 0) throw badRequest("Chọn đơn vị thực tập.");
        store.assignOrganisation(accountId(session), dossierId, request.organisationId());
        return new ApiMessage("Đã bổ sung đơn vị và chuyển hồ sơ sang chờ duyệt.");
    }

    @PostMapping("/dossiers/{dossierId}/intake")
    public ApiMessage receiveDossier(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        store.receiveDossier(accountId(session), dossierId);
        return new ApiMessage("Đã xác nhận tiếp nhận hồ sơ.");
    }

    @PostMapping("/dossiers/{dossierId}/decision")
    public ApiMessage decide(@RequestHeader(value = "Authorization", required = false) String authorization,
                             @PathVariable long dossierId, @RequestBody DecisionRequest request)
            throws RemoteException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "TRUONG_KHOA");
        if (request == null || (!request.approve() && blank(request.reason())))
            throw badRequest("Nhập lý do từ chối hồ sơ.");
        sessions.decide(session.token(), dossierId, request.approve(), request.reason() == null ? "" : request.reason().trim());
        return new ApiMessage(request.approve() ? "Đã duyệt hồ sơ." : "Đã từ chối hồ sơ.");
    }

    @GetMapping("/monitoring/intake")
    public List<DossierItem> monitoring(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA",
                "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "QUAN_TRI");
        return store.listWorkflowDossiers(accountId(session));
    }

    private Session current(String authorization) throws RemoteException {
        try {
            return sessions.currentSession(AuthApiController.token(authorization));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    private static long accountId(Session session) {
        return session.accountId();
    }

    private static void requireRole(Session session, String... roles) {
        for (String role : roles) if (role.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static void validateRound(RoundDraft draft) {
        if (draft == null || draft.departmentId() <= 0 || blank(draft.name()) || blank(draft.semester())
                || blank(draft.schoolYear()) || draft.startDate() == null || draft.endDate() == null
                || draft.opensAt() == null || draft.closesAt() == null || draft.reportAt() == null)
            throw badRequest("Thiếu thông tin kế hoạch hoặc đợt.");
        if (draft.name().length() > 200 || draft.semester().length() > 30 || draft.schoolYear().length() > 20)
            throw badRequest("Tên đợt, học kỳ hoặc năm học vượt quá độ dài cho phép.");
        if (draft.endDate().isBefore(draft.startDate()) || draft.closesAt().isBefore(draft.opensAt()))
            throw badRequest("Ngày kết thúc phải sau ngày bắt đầu.");
        if (draft.reportAt().toLocalDate().isBefore(draft.startDate()))
            throw badRequest("Lịch báo cáo không được trước ngày bắt đầu thực tập.");
        if (draft.proposal() != null && draft.proposal().length() > 10000)
            throw badRequest("Nội dung đề xuất tối đa 10.000 ký tự.");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
