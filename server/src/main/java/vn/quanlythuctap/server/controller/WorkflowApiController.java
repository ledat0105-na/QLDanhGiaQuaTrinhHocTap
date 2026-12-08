package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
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
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowFlow;
import vn.quanlythuctap.server.model.WorkflowStore.*;
import vn.quanlythuctap.server.model.CourseGradeService;

@RestController
@RequestMapping("/api")
public final class WorkflowApiController {
    public record RoundStatusRequest(String status) {}
    public record EligibilityRequest(long studentId, boolean eligible, String reason, List<CriterionDraft> criteria) {}
    public record DossierRequest(long roundId, Long organisationId, String position, String description,Long advisorAccountId) {public DossierRequest(long roundId,Long organisationId,String position,String description){this(roundId,organisationId,position,description,null);}}
    public record AdvisorRequest(long advisorAccountId) {}
    public record OrganisationRequest(long organisationId) {}
    public record DecisionRequest(boolean approve, String reason) {}
    public record DossierReviewRequest(String comment) {}
    public record HostDecisionRequest(boolean accepted, String reason, Long managerAccountId, Long instructorAccountId,
                                      java.time.LocalDate startDate, java.time.LocalDate endDate, String location, String rules) {}
    public record VerificationRequest(boolean passed, String reason, String evidence,String result,java.time.LocalDate deadline,java.time.LocalDate taskDeadline) {}
    public record SupplementRequest(String position, String description, String evidence) {}
    public record ApiMessage(String message) {}
    public record StudentGradeView(String semester, String schoolYear, String roundName, String classCode,
                                   java.math.BigDecimal score, String conclusion, String comments,
                                   LocalDateTime publishedAt,
                                   List<CourseGradeService.ComponentScore> components,
                                   String attendanceStatus, String absenceReason) {
        public StudentGradeView { components = components == null ? List.of() : List.copyOf(components); }
    }
    public record PublicDossierView(boolean found, String roundName, String status, String submittedAt) {}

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
        requireRole(session, "GIAO_VU", "QUAN_TRI");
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
            throws RemoteException, SQLException,BusinessException {
        var actor=current(authorization);requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        return store.listStudents(store.scopedFaculty(actor.accountId(),departmentId));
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
            throws RemoteException, SQLException, BusinessException {
        requireRole(current(authorization), "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        var session=current(authorization);
        if(store.listPlanRounds(session.accountId()).stream().noneMatch(r->r.id()==roundId))throw badRequest("Đợt ngoài phạm vi được phân công.");
        return store.listEligibility(roundId);
    }

    @PostMapping("/rounds/{roundId}/eligibility")
    public EligibilityResult saveEligibility(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable long roundId, @RequestBody EligibilityRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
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
        requireRole(current(authorization), "SINH_VIEN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        return store.listAdvisors();
    }

    @GetMapping("/dossiers")
    public List<DossierItem> dossiers(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        return store.listWorkflowDossiers(accountId(session));
    }

    @GetMapping("/tra-cuu/ho-so")
    public PublicDossierView lookupPublicDossier(@RequestParam String mssv) throws SQLException {
        String code = mssv == null ? "" : mssv.trim();
        if (!code.matches("[A-Za-z0-9._-]{3,30}"))
            throw badRequest("MSSV cần có từ 3 đến 30 ký tự chữ hoặc số.");
        Optional<PublicDossierStatus> status = store.findPublicDossierByStudentCode(code);
        return status.map(item -> new PublicDossierView(true, item.roundName(), item.status(),
                        item.submittedAt() == null ? null : item.submittedAt().toString()))
                .orElseGet(() -> new PublicDossierView(false, "", "", null));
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
            throws RemoteException, BusinessException,SQLException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        if (request == null || request.roundId() <= 0 || blank(request.position()))
            throw badRequest("Chọn đợt và nhập vị trí dự kiến.");
        if (request.position().length() > 200 || (request.description() != null && request.description().length() > 4000))
            throw badRequest("Vị trí tối đa 200 và mô tả tối đa 4.000 ký tự.");
        if(request.advisorAccountId()!=null&&store.listAdvisors().stream().noneMatch(a->a.accountId()==request.advisorAccountId()))throw badRequest("GVHD không hợp lệ.");
        sessions.submit(session.token(), request.roundId(), request.organisationId() == null ? 0 : request.organisationId(),
                request.position().trim(), request.description() == null ? "" : request.description().trim());
        if(request.advisorAccountId()!=null){var item=store.listWorkflowDossiers(session.accountId()).stream().filter(d->d.roundId()==request.roundId()).findFirst().orElseThrow();long faculty=store.listStudents(0).stream().filter(x->x.accountId()==session.accountId()).findFirst().orElseThrow().departmentId();store.pipeline().change(WorkflowPipeline.dossier(item.id()),(c,old)->WorkflowFlow.move(store,old,session.accountId(),"DE_NGHI_GVHD","GIAO_VU",faculty,null,"Sinh viên đề nghị GVHD","",java.util.Map.of("proposedAdvisor",""+request.advisorAccountId())));}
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
        requireRole(session, "GIAO_VU");
        store.receiveDossier(accountId(session), dossierId);
        return new ApiMessage("Đã xác nhận tiếp nhận hồ sơ.");
    }

    @GetMapping("/dossiers/{dossierId}/unit-contacts")
    public List<UnitContactSummary> unitContacts(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                  @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
        return store.listUnitContacts(accountId(session), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/unit-decision")
    public ApiMessage decideByHostUnit(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long dossierId, @RequestBody HostDecisionRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
        if (request == null) throw badRequest("Thiếu thông tin phản hồi của đơn vị.");
        if (!request.accepted() && blank(request.reason())) throw badRequest("Nhập lý do đơn vị chưa thể tiếp nhận.");
        if (request.reason() != null && request.reason().length() > 4000) throw badRequest("Lý do tối đa 4.000 ký tự.");
        if (request.accepted()) {
            if (request.managerAccountId() == null || request.instructorAccountId() == null
                    || request.startDate() == null || request.endDate() == null
                    || request.endDate().isBefore(request.startDate()) || blank(request.location()) || blank(request.rules()))
                throw badRequest("Khi nhận thực tập cần chọn quản lý, người hướng dẫn, thời gian, địa điểm và quy định.");
            if (request.location().length() > 500 || request.rules().length() > 4000)
                throw badRequest("Địa điểm tối đa 500 và quy định tối đa 4.000 ký tự.");
        }
        store.decideByHostUnit(accountId(session), dossierId, new UnitDecisionDraft(request.accepted(),
                request.reason() == null ? "" : request.reason().trim(), request.managerAccountId(), request.instructorAccountId(),
                request.startDate(), request.endDate(), request.location() == null ? "" : request.location().trim(),
                request.rules() == null ? "" : request.rules().trim()));
        return new ApiMessage(request.accepted() ? "Đơn vị đã xác nhận tiếp nhận và phân công người phụ trách."
                : "Đơn vị từ chối; hồ sơ đã được trả về Khoa để xử lý.");
    }

    @GetMapping("/dossiers/{dossierId}/verifications")
    public List<DossierVerification> dossierVerifications(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long dossierId) throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU",
                "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "PHO_KHOA", "TRUONG_KHOA", "QUAN_TRI");
        return store.listDossierVerifications(accountId(session), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/verification")
    public ApiMessage verifyDossier(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable long dossierId, @RequestBody VerificationRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        String domain = switch (session.role()) {
            case "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV" -> "CTSV";
            case "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO" -> "DAO_TAO";
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò hiện tại không được xác minh hồ sơ.");
        };
        if (request == null || blank(request.evidence())) throw badRequest("Ghi rõ giấy tờ hoặc nội dung đã đối chiếu.");
        if (!request.passed() && blank(request.reason())) throw badRequest("Nhập nội dung cần sinh viên bổ sung.");
        if (request.reason() != null && request.reason().length() > 4000 || request.evidence().length() > 4000)
            throw badRequest("Nhận xét và minh chứng tối đa 4.000 ký tự.");
        store.verifyDossier(accountId(session), dossierId, domain,
                new VerificationDraft(request.passed(), request.reason() == null ? "" : request.reason().trim(), request.evidence().trim(),request.result(),request.deadline(),request.taskDeadline()));
        return new ApiMessage(request.passed() ? "Đã xác nhận hồ sơ đạt yêu cầu." : "Đã yêu cầu sinh viên bổ sung hồ sơ.");
    }

    @PutMapping("/dossiers/{dossierId}/supplement")
    public ApiMessage supplementDossier(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable long dossierId, @RequestBody SupplementRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        if (request == null || blank(request.position()) || blank(request.evidence()))
            throw badRequest("Nhập vị trí và ghi rõ tài liệu/nội dung vừa bổ sung.");
        if (request.position().length() > 200 || request.evidence().length() > 4000
                || request.description() != null && request.description().length() > 4000)
            throw badRequest("Vị trí tối đa 200, mô tả và minh chứng tối đa 4.000 ký tự.");
        store.supplementDossier(accountId(session), dossierId, request.position().trim(),
                request.description() == null ? "" : request.description().trim(), request.evidence().trim());
        return new ApiMessage("Đã gửi lại hồ sơ bổ sung để Phòng Đào tạo và CTSV xác minh.");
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

    @PostMapping("/dossiers/{dossierId}/faculty-review")
    public ApiMessage facultyReviewDossier(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable long dossierId, @RequestBody DossierReviewRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "PHO_KHOA");
        if (request == null || blank(request.comment())) throw badRequest("Nhập ý kiến rà soát chuyên môn của Khoa.");
        if (request.comment().length() > 10000) throw badRequest("Ý kiến rà soát tối đa 10.000 ký tự.");
        store.reviewDossier(accountId(session), dossierId, request.comment().trim());
        return new ApiMessage("Đã ghi nhận bước Phó khoa rà soát hồ sơ.");
    }

    @GetMapping("/monitoring/intake")
    public List<DossierItem> monitoring(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA",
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
