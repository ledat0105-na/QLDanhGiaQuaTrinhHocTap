package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.theodoi.TrackingStore.*;

/** REST API độc lập cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03 - Trương Văn Trà). */
@RestController
@RequestMapping("/api/tracking")
public final class TrackingApiController {
    public record ScheduleRequest(LocalDate startDate, LocalDate endDate, String task,
                                  String expectedDeliverable, String status) {}
    public record LogRequest(long scheduleId, LocalDate date, String content, String result,
                             LocalDateTime checkIn, LocalDateTime checkOut, String evidence) {}
    public record LogConfirmRequest(String attendanceStatus, String comment) {}
    public record IncidentCreateRequest(String eventType, String content, Long assigneeAccountId, String resolution) {}
    public record IncidentUpdateRequest(Long assigneeAccountId, String resolution, String status) {}
    public record CriteriaSaveRequest(List<RubricCriterionDraft> criteria) {}
    public record CommentSheetRequest(String generalComment, boolean submit) {}
    public record ScoreSheetRequest(String generalComment, boolean submit, List<ScoreLineDraft> scores) {}
    public record NoteRequest(String note) {}
    public record FacultyReviewRequest(String comment) {}
    public record FacultyApproveRequest(boolean approve, String reason) {}
    public record ApiMessage(String message) {}

    private final TrackingStore store;
    private final InternshipController sessions;

    public TrackingApiController(TrackingStore store, InternshipController sessions) {
        this.store = store;
        this.sessions = sessions;
    }

    @GetMapping("/progress")
    public ProgressReport progress(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @RequestParam(required = false) Long roundId)
            throws RemoteException, SQLException, BusinessException {
        return store.getProgressReport(current(authorization).accountId(), roundId);
    }

    @GetMapping("/dossiers/{dossierId}/assignees")
    public List<AssigneeOption> assignees(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.listTrackingAssignees(current(authorization).accountId(), dossierId);
    }

    @GetMapping("/dossiers/{dossierId}/history")
    public List<HistoryItem> history(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.listDossierHistory(current(authorization).accountId(), dossierId);
    }

    @GetMapping("/dossiers/{dossierId}/schedules")
    public List<ScheduleItem> schedules(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.listSchedules(current(authorization).accountId(), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/schedules")
    public ScheduleItem createSchedule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long dossierId, @RequestBody ScheduleRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        return store.createSchedule(session.accountId(), dossierId, validateSchedule(request));
    }

    @PutMapping("/schedules/{scheduleId}")
    public ScheduleItem updateSchedule(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long scheduleId, @RequestBody ScheduleRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        return store.updateSchedule(session.accountId(), scheduleId, validateSchedule(request));
    }

    @GetMapping("/dossiers/{dossierId}/logs")
    public DossierLogsView logs(@RequestHeader(value = "Authorization", required = false) String authorization,
                                @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.listLogsAndAttendance(current(authorization).accountId(), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/logs")
    public LogItem createLog(@RequestHeader(value = "Authorization", required = false) String authorization,
                             @PathVariable long dossierId, @RequestBody LogRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        return store.createLog(session.accountId(), dossierId, validateLog(request, true));
    }

    @PutMapping("/logs/{logId}")
    public LogItem updateLog(@RequestHeader(value = "Authorization", required = false) String authorization,
                             @PathVariable long logId, @RequestBody LogRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        return store.updateLog(session.accountId(), logId, validateLog(request, false));
    }

    @PostMapping("/logs/{logId}/confirm")
    public LogItem confirmLog(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @PathVariable long logId, @RequestBody LogConfirmRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN");
        if (request == null || blank(request.attendanceStatus())) {
            throw badRequest("Chọn trạng thái chuyên cần để xác nhận.");
        }
        String comment = request.comment() == null ? "" : request.comment().trim();
        if (comment.length() > 4000) throw badRequest("Nhận xét nhật ký tối đa 4.000 ký tự.");
        return store.confirmLog(session.accountId(), logId, request.attendanceStatus().trim(), comment);
    }

    @GetMapping("/dossiers/{dossierId}/incidents")
    public List<IncidentItem> incidents(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.listIncidents(current(authorization).accountId(), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/incidents")
    public IncidentItem createIncident(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long dossierId, @RequestBody IncidentCreateRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        if (request == null || blank(request.eventType()) || blank(request.content())) {
            throw badRequest("Cần nhập loại sự kiện và nội dung phản ánh/giám sát.");
        }
        if (request.content().length() > 10000) throw badRequest("Nội dung tối đa 10.000 ký tự.");
        String resolution = request.resolution() == null ? "" : request.resolution().trim();
        if (resolution.length() > 10000) throw badRequest("Hướng xử lý tối đa 10.000 ký tự.");
        return store.createIncident(session.accountId(), dossierId,
                new IncidentDraft(request.eventType().trim(), request.content().trim(),
                        request.assigneeAccountId(), resolution));
    }

    @PutMapping("/incidents/{incidentId}")
    public IncidentItem updateIncident(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long incidentId, @RequestBody IncidentUpdateRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        if (request == null || blank(request.status())) {
            throw badRequest("Chọn trạng thái xử lý sự cố.");
        }
        String resolution = request.resolution() == null ? null : request.resolution().trim();
        if (resolution != null && resolution.length() > 10000) throw badRequest("Hướng xử lý tối đa 10.000 ký tự.");
        return store.updateIncident(session.accountId(), incidentId,
                new IncidentUpdate(request.assigneeAccountId(), resolution, request.status().trim()));
    }

    @GetMapping("/rounds/{roundId}/criteria")
    public List<RubricCriterion> criteria(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @PathVariable long roundId)
            throws RemoteException, SQLException, BusinessException {
        return store.listRubricCriteria(current(authorization).accountId(), roundId);
    }

    @PostMapping("/rounds/{roundId}/criteria")
    public List<RubricCriterion> saveCriteria(@RequestHeader(value = "Authorization", required = false) String authorization,
                                              @PathVariable long roundId, @RequestBody CriteriaSaveRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        if (request == null || request.criteria() == null || request.criteria().isEmpty() || request.criteria().size() > 20) {
            throw badRequest("Cần nhập từ 1 đến 20 tiêu chí chấm điểm.");
        }
        List<RubricCriterionDraft> clean = request.criteria().stream().map(c -> {
            if (c == null || blank(c.name()) || c.maxScore() == null || c.weight() == null) {
                throw badRequest("Mỗi tiêu chí cần tên, điểm tối đa và trọng số.");
            }
            if (c.name().trim().length() > 200) throw badRequest("Tên tiêu chí tối đa 200 ký tự.");
            if (c.maxScore().compareTo(BigDecimal.ZERO) <= 0 || c.maxScore().compareTo(new BigDecimal("100")) > 0) {
                throw badRequest("Điểm tối đa phải lớn hơn 0 và không quá 100.");
            }
            if (c.weight().compareTo(BigDecimal.ZERO) < 0 || c.weight().compareTo(new BigDecimal("100")) > 0) {
                throw badRequest("Trọng số mỗi tiêu chí phải từ 0 đến 100.");
            }
            return new RubricCriterionDraft(c.name().trim(), c.maxScore(), c.weight(), c.order());
        }).toList();
        return store.saveRubricCriteria(session.accountId(), roundId, clean);
    }

    @GetMapping("/dossiers/{dossierId}/evaluations")
    public EvaluationBundle evaluations(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable long dossierId)
            throws RemoteException, SQLException, BusinessException {
        return store.getEvaluationBundle(current(authorization).accountId(), dossierId);
    }

    @PostMapping("/dossiers/{dossierId}/evaluations/comment")
    public EvaluationSheet saveComment(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable long dossierId, @RequestBody CommentSheetRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        if (request == null || blank(request.generalComment())) {
            throw badRequest("Nhập nội dung nhận xét thực tập (thái độ, kỹ năng, chất lượng công việc).");
        }
        if (request.generalComment().length() > 10000) throw badRequest("Nội dung nhận xét tối đa 10.000 ký tự.");
        return store.saveCommentSheet(session.accountId(), dossierId, request.generalComment().trim(), request.submit());
    }

    @PostMapping("/dossiers/{dossierId}/evaluations/score")
    public EvaluationSheet saveScore(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable long dossierId, @RequestBody ScoreSheetRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        if (request == null || request.scores() == null || request.scores().isEmpty()) {
            throw badRequest("Nhập điểm theo từng tiêu chí trước khi lưu phiếu chấm điểm.");
        }
        String comment = request.generalComment() == null ? "" : request.generalComment().trim();
        if (comment.length() > 10000) throw badRequest("Nhận xét chung tối đa 10.000 ký tự.");
        List<ScoreLineDraft> clean = request.scores().stream().map(line -> {
            if (line == null || line.criterionId() <= 0 || line.score() == null) {
                throw badRequest("Mỗi dòng điểm cần chọn tiêu chí và nhập điểm hợp lệ.");
            }
            String lineComment = line.comment() == null ? "" : line.comment().trim();
            if (lineComment.length() > 4000) throw badRequest("Nhận xét tiêu chí tối đa 4.000 ký tự.");
            return new ScoreLineDraft(line.criterionId(), line.score(), lineComment);
        }).toList();
        return store.saveScoreSheet(session.accountId(), dossierId, comment, request.submit(), clean);
    }

    @PostMapping("/dossiers/{dossierId}/result/unit-confirm")
    public InternshipResult unitConfirm(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable long dossierId, @RequestBody(required = false) NoteRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "DON_VI_THUC_TAP", "NGUOI_QUAN_LY_THUC_TAP", "QUAN_TRI");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        return store.unitConfirmResult(session.accountId(), dossierId, note);
    }

    @PostMapping("/dossiers/{dossierId}/result/faculty-review")
    public ApiMessage facultyReview(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable long dossierId, @RequestBody FacultyReviewRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "PHO_KHOA", "TRUONG_KHOA", "GIAO_VU", "QUAN_TRI");
        if (request == null || blank(request.comment())) throw badRequest("Nhập ý kiến rà soát chuyên môn.");
        store.facultyReviewResult(session.accountId(), dossierId, request.comment().trim());
        return new ApiMessage("Đã ghi nhận ý kiến rà soát chuyên môn của Khoa.");
    }

    @PostMapping("/dossiers/{dossierId}/result/faculty-approve")
    public InternshipResult facultyApprove(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable long dossierId, @RequestBody FacultyApproveRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "TRUONG_KHOA", "QUAN_TRI");
        if (request == null) throw badRequest("Thiếu quyết định phê duyệt kết quả.");
        if (!request.approve() && blank(request.reason())) {
            throw badRequest("Nhập lý do khi trả lại kết quả thực tập.");
        }
        return store.facultyApproveResult(session.accountId(), dossierId, request.approve(),
                request.reason() == null ? "" : request.reason().trim());
    }

    @PostMapping("/dossiers/{dossierId}/result/academic-record")
    public InternshipResult academicRecord(@RequestHeader(value = "Authorization", required = false) String authorization,
                                           @PathVariable long dossierId, @RequestBody(required = false) NoteRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        return store.academicRecordResult(session.accountId(), dossierId, note);
    }

    private ScheduleDraft validateSchedule(ScheduleRequest req) {
        if (req == null || req.startDate() == null || req.endDate() == null
                || blank(req.task()) || blank(req.expectedDeliverable())) {
            throw badRequest("Cần nhập ngày bắt đầu, ngày kết thúc, nhiệm vụ và sản phẩm dự kiến.");
        }
        if (req.endDate().isBefore(req.startDate())) throw badRequest("Ngày kết thúc không được trước ngày bắt đầu.");
        if (req.task().length() > 4000 || req.expectedDeliverable().length() > 4000) {
            throw badRequest("Nhiệm vụ và sản phẩm dự kiến tối đa 4.000 ký tự.");
        }
        return new ScheduleDraft(req.startDate(), req.endDate(), req.task().trim(),
                req.expectedDeliverable().trim(), req.status() == null ? "DU_KIEN" : req.status().trim());
    }

    private LogDraft validateLog(LogRequest req, boolean requireKey) {
        if (req == null || blank(req.content()) || blank(req.result())) {
            throw badRequest("Cần nhập nội dung công việc và kết quả thực hiện.");
        }
        if (requireKey && (req.scheduleId() <= 0 || req.date() == null)) {
            throw badRequest("Cần chọn mục lịch biểu và ngày ghi nhật ký.");
        }
        if (req.content().length() > 10000 || req.result().length() > 10000) {
            throw badRequest("Nội dung và kết quả nhật ký tối đa 10.000 ký tự.");
        }
        String evidence = req.evidence() == null ? "" : req.evidence().trim();
        if (evidence.length() > 1000) throw badRequest("Đường dẫn/mô tả minh chứng tối đa 1.000 ký tự.");
        if (req.checkIn() != null && req.checkOut() != null && req.checkOut().isBefore(req.checkIn())) {
            throw badRequest("Giờ ra không được trước giờ vào.");
        }
        return new LogDraft(req.scheduleId(), req.date(), req.content().trim(), req.result().trim(),
                req.checkIn(), req.checkOut(), evidence);
    }

    private Session current(String authorization) throws RemoteException {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() <= 7) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Cần đăng nhập để tiếp tục.");
        }
        try {
            return sessions.currentSession(authorization.substring(7).trim());
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    private static void requireRole(Session session, String... roles) {
        for (String role : roles) if (role.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static ResponseStatusException badRequest(String msg) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, msg);
    }
}
