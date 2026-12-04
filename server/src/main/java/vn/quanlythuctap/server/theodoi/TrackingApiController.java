package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.controller.AuthApiController;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.socket.*;
import vn.quanlythuctap.server.theodoi.TrackingStore.*;

/** Socket Controller cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03). */
@SocketEndpoint("/api/tracking")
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

    @SocketRoute(operation = "READ", value = "/progress")
    public ProgressReport progress(@SocketToken String token,
                                   @SocketParam(value = "roundId", required = false) Long roundId)
            throws SQLException, BusinessException {
        return store.getProgressReport(current(token).accountId(), roundId);
    }

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/assignees")
    public List<AssigneeOption> assignees(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.listTrackingAssignees(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/history")
    public List<HistoryItem> history(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.listDossierHistory(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/schedules")
    public List<ScheduleItem> schedules(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.listSchedules(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/schedules")
    public ScheduleItem createSchedule(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                       @SocketBody ScheduleRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        return store.createSchedule(session.accountId(), dossierId, validateSchedule(request));
    }

    @SocketRoute(operation = "UPDATE", value = "/schedules/{scheduleId}")
    public ScheduleItem updateSchedule(@SocketToken String token, @SocketPath("scheduleId") long scheduleId,
                                       @SocketBody ScheduleRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        return store.updateSchedule(session.accountId(), scheduleId, validateSchedule(request));
    }

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/logs")
    public DossierLogsView logs(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.listLogsAndAttendance(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/logs")
    public LogItem createLog(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                             @SocketBody LogRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "SINH_VIEN");
        return store.createLog(session.accountId(), dossierId, validateLog(request, true));
    }

    @SocketRoute(operation = "UPDATE", value = "/logs/{logId}")
    public LogItem updateLog(@SocketToken String token, @SocketPath("logId") long logId,
                             @SocketBody LogRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "SINH_VIEN");
        return store.updateLog(session.accountId(), logId, validateLog(request, false));
    }

    @SocketRoute(operation = "CREATE", value = "/logs/{logId}/confirm")
    public LogItem confirmLog(@SocketToken String token, @SocketPath("logId") long logId,
                              @SocketBody LogConfirmRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN");
        if (request == null || blank(request.attendanceStatus())) {
            throw badRequest("Chọn trạng thái chuyên cần để xác nhận.");
        }
        String comment = request.comment() == null ? "" : request.comment().trim();
        if (comment.length() > 4000) throw badRequest("Nhận xét nhật ký tối đa 4.000 ký tự.");
        return store.confirmLog(session.accountId(), logId, request.attendanceStatus().trim(), comment);
    }

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/incidents")
    public List<IncidentItem> incidents(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.listIncidents(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/incidents")
    public IncidentItem createIncident(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                       @SocketBody IncidentCreateRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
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

    @SocketRoute(operation = "UPDATE", value = "/incidents/{incidentId}")
    public IncidentItem updateIncident(@SocketToken String token, @SocketPath("incidentId") long incidentId,
                                       @SocketBody IncidentUpdateRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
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

    @SocketRoute(operation = "READ", value = "/rounds/{roundId}/criteria")
    public List<RubricCriterion> criteria(@SocketToken String token, @SocketPath("roundId") long roundId)
            throws SQLException, BusinessException {
        return store.listRubricCriteria(current(token).accountId(), roundId);
    }

    @SocketRoute(operation = "CREATE", value = "/rounds/{roundId}/criteria")
    public List<RubricCriterion> saveCriteria(@SocketToken String token, @SocketPath("roundId") long roundId,
                                              @SocketBody CriteriaSaveRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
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

    @SocketRoute(operation = "READ", value = "/dossiers/{dossierId}/evaluations")
    public EvaluationBundle evaluations(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException, BusinessException {
        return store.getEvaluationBundle(current(token).accountId(), dossierId);
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/evaluations/comment")
    public EvaluationSheet saveComment(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                       @SocketBody CommentSheetRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        if (request == null || blank(request.generalComment())) {
            throw badRequest("Nhập nội dung nhận xét thực tập (thái độ, kỹ năng, chất lượng công việc).");
        }
        if (request.generalComment().length() > 10000) throw badRequest("Nội dung nhận xét tối đa 10.000 ký tự.");
        return store.saveCommentSheet(session.accountId(), dossierId, request.generalComment().trim(), request.submit());
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/evaluations/score")
    public EvaluationSheet saveScore(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                     @SocketBody ScoreSheetRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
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

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/result/unit-confirm")
    public InternshipResult unitConfirm(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                        @SocketBody(required = false) NoteRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "DON_VI_THUC_TAP");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        return store.unitConfirmResult(session.accountId(), dossierId, note);
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/result/faculty-review")
    public ApiMessage facultyReview(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                    @SocketBody FacultyReviewRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "PHO_KHOA");
        if (request == null || blank(request.comment())) throw badRequest("Nhập ý kiến rà soát chuyên môn.");
        store.facultyReviewResult(session.accountId(), dossierId, request.comment().trim());
        return new ApiMessage("Đã ghi nhận ý kiến rà soát chuyên môn của Khoa.");
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/result/faculty-approve")
    public InternshipResult facultyApprove(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                           @SocketBody FacultyApproveRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "TRUONG_KHOA");
        if (request == null) throw badRequest("Thiếu quyết định phê duyệt kết quả.");
        if (!request.approve() && blank(request.reason())) {
            throw badRequest("Nhập lý do khi trả lại kết quả thực tập.");
        }
        return store.facultyApproveResult(session.accountId(), dossierId, request.approve(),
                request.reason() == null ? "" : request.reason().trim());
    }

    @SocketRoute(operation = "CREATE", value = "/dossiers/{dossierId}/result/academic-record")
    public InternshipResult academicRecord(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                                           @SocketBody(required = false) NoteRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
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

    private Session current(String token) throws SQLException {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }

    private static void requireRole(Session session, String... roles) {
        for (String role : roles) if (role.equals(session.role())) return;
        throw SocketFailure.forbidden("Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static SocketFailure badRequest(String msg) { return SocketFailure.badRequest(msg); }
}
