package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.controller.WorkflowApiController.VerificationRequest;
import vn.quanlythuctap.server.model.Passwords;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowFlow;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowPipeline.Command;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.AccountDraft;
import vn.quanlythuctap.server.model.WorkflowStore.StudentDraft;
import vn.quanlythuctap.server.model.WorkflowStore.StudentProfile;
import vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Socket handlers for WorkflowWindow JSON operations (Phase 10.3A).
 * Reuses WorkflowProcessService, WorkflowExtensions, WorkflowEvidence.list, WorkflowStore,
 * and TrackingStore with exact REST RBAC and validation. Does NOT handle file upload/download.
 */
final class WorkflowSocketHandlers {
    private final ObjectMapper json;
    private final WorkflowStore store;
    private final WorkflowProcessService process;
    private final WorkflowExtensions extensions;
    private final WorkflowEvidence evidence;
    private final SocketEvidenceTransferService evidenceTransfer;
    private final TrackingStore tracking;

    WorkflowSocketHandlers(
            ObjectMapper json,
            WorkflowStore store,
            WorkflowProcessService process,
            WorkflowExtensions extensions,
            WorkflowEvidence evidence,
            TrackingStore tracking
    ) {
        this.json = json;
        this.store = store;
        this.process = process;
        this.extensions = extensions;
        this.evidence = evidence;
        this.evidenceTransfer = evidence == null ? null : new SocketEvidenceTransferService(evidence);
        this.tracking = tracking;
    }

    Object handle(Session actor, String action, JsonNode payload) throws Exception {
        return switch (action) {
            case "WF_CASES" -> process.cases(actor.accountId());
            case "WF_CANDIDATES" -> process.candidates(actor.accountId());
            case "WF_ROUNDS" -> process.rounds(actor.accountId());
            case "EVIDENCE_LIST" -> evidence.list(
                    actor.accountId(),
                    reqText(payload, "resource", "Nguồn minh chứng"),
                    reqPositiveLong(payload, "id", "Mã đối tượng")
            );
            case "EVIDENCE_UPLOAD_INIT" -> evidenceTransfer.initUpload(
                    actor.accountId(),
                    reqText(payload, "resource", "Nguồn minh chứng"),
                    reqPositiveLong(payload, "id", "Mã đối tượng"),
                    reqText(payload, "filename", "Tên tệp"),
                    reqText(payload, "category", "Loại minh chứng"),
                    payload.path("totalSize").asLong(-1),
                    payload.path("totalChunks").asInt(-1),
                    reqText(payload, "sha256", "Mã băm SHA-256")
            );
            case "EVIDENCE_UPLOAD_CHUNK" -> evidenceTransfer.uploadChunk(
                    actor.accountId(),
                    reqText(payload, "uploadId", "Mã phiên tải lên"),
                    payload.path("chunkIndex").asInt(-1),
                    reqText(payload, "dataBase64", "Dữ liệu mảnh")
            );
            case "EVIDENCE_UPLOAD_COMPLETE" -> evidenceTransfer.completeUpload(
                    actor.accountId(),
                    reqText(payload, "uploadId", "Mã phiên tải lên")
            );
            case "EVIDENCE_UPLOAD_ABORT" -> evidenceTransfer.abortUpload(
                    actor.accountId(),
                    payload.path("uploadId").asText("")
            );
            case "EVIDENCE_DOWNLOAD_INIT" -> evidenceTransfer.initDownload(
                    actor.accountId(),
                    reqText(payload, "resource", "Nguồn minh chứng"),
                    reqPositiveLong(payload, "id", "Mã đối tượng"),
                    reqText(payload, "uuid", "Mã tệp minh chứng")
            );
            case "EVIDENCE_DOWNLOAD_CHUNK" -> evidenceTransfer.downloadChunk(
                    actor.accountId(),
                    reqText(payload, "downloadId", "Mã phiên tải xuống"),
                    payload.path("chunkIndex").asInt(-1)
            );
            case "WF_PRELIMINARY" -> process.preliminary(
                    actor.accountId(),
                    reqPositiveLong(payload, "studentId", "Mã sinh viên"),
                    parseCommand(payload)
            );
            case "WF_PLAN_STEP" -> extensions.round(
                    actor.accountId(),
                    reqPositiveLong(payload, "roundId", "Mã đợt"),
                    parseCommand(payload)
            );
            case "WF_DOSSIER_PROCESS" -> process.process(
                    actor.accountId(),
                    reqPositiveLong(payload, "dossierId", "Mã hồ sơ"),
                    parseCommand(payload)
            );
            case "WF_FINAL_REPORT" -> process.finalReport(
                    actor.accountId(),
                    reqPositiveLong(payload, "dossierId", "Mã hồ sơ"),
                    parseCommand(payload)
            );
            case "WF_FINAL_CHECKLIST" -> process.finalChecklist(
                    actor.accountId(),
                    reqPositiveLong(payload, "dossierId", "Mã hồ sơ"),
                    parseCommand(payload)
            );
            case "WF_DOSSIER_ADJUST" -> extensions.dossier(
                    actor.accountId(),
                    reqPositiveLong(payload, "dossierId", "Mã hồ sơ"),
                    parseCommand(payload)
            );
            case "WF_DOSSIER_VERIFY" -> verifyDossier(actor, payload);
            case "WF_DOSSIER_FACULTY_REVIEW" -> facultyReviewDossier(actor, payload);
            case "WF_ADVISORS" -> {
                requireRole(actor, "SINH_VIEN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
                yield store.listAdvisors();
            }
            case "WF_DOSSIER_ASSIGN_ADVISOR" -> assignAdvisor(actor, payload);
            case "WF_DOSSIER_INTAKE" -> receiveDossier(actor, payload);
            case "WF_UNIT_CONTACTS" -> listUnitContacts(actor, payload);
            case "WF_DOSSIER_UNIT_DECISION" -> decideByHostUnit(actor, payload);
            case "WF_CREDIT_CLASS_VIEW" -> creditClassView(actor, payload);
            case "WF_CREDIT_THRESHOLD_SAVE" -> saveCreditThreshold(actor, payload);
            case "WF_CREDIT_SAVE" -> saveStudentCredit(actor, payload);
            case "WF_CREDIT_VERIFY" -> verifyStudentCredit(actor, payload);
            case "WF_CREDIT_HISTORY" -> creditHistory(actor, payload);
            case "WF_CREDIT_PROPOSE" -> proposeCreditQualified(actor, payload);
            case "WF_STUDENT_SUBMISSION_CHECK" -> studentSubmissionCheck(actor);
            case "NOTIFICATIONS_LIST" -> notificationsList(actor);
            case "NOTIFICATIONS_READ" -> notificationsRead(actor, payload);
            case "TRACKING_UNIT_CONFIRM" -> unitConfirm(actor, payload);
            case "TRACKING_FACULTY_REVIEW" -> trackingFacultyReview(actor, payload);
            case "TRACKING_FACULTY_APPROVE" -> trackingFacultyApprove(actor, payload);
            case "TRACKING_ACADEMIC_RECORD" -> trackingAcademicRecord(actor, payload);
            case "TRACKING_CRITERIA_LIST" -> tracking.listRubricCriteria(actor.accountId(), reqPositiveLong(payload, "roundId", "Mã đợt"));
            case "TRACKING_CRITERIA_SAVE" -> saveRubricCriteria(actor, payload);
            case "TRACKING_SCHEDULES_LIST" -> tracking.listSchedules(actor.accountId(), reqPositiveLong(payload, "dossierId", "Mã hồ sơ"));
            case "TRACKING_SCHEDULE_CREATE" -> createSchedule(actor, payload);
            case "TRACKING_SCHEDULE_UPDATE" -> updateSchedule(actor, payload);
            case "TRACKING_LOGS_LIST" -> tracking.listLogsAndAttendance(actor.accountId(), reqPositiveLong(payload, "dossierId", "Mã hồ sơ"));
            case "TRACKING_LOG_CREATE" -> createLog(actor, payload);
            case "TRACKING_LOG_UPDATE" -> updateLog(actor, payload);
            case "TRACKING_LOG_CONFIRM" -> confirmLog(actor, payload);
            case "TRACKING_EVALUATIONS_GET" -> tracking.getEvaluationBundle(actor.accountId(), reqPositiveLong(payload, "dossierId", "Mã hồ sơ"));
            case "TRACKING_COMMENT_SAVE" -> saveCommentSheet(actor, payload);
            case "TRACKING_SCORE_SAVE" -> saveScoreSheet(actor, payload);
            case "ACCOUNT_LIST" -> { requireRole(actor, "QUAN_TRI"); yield store.listManagedAccounts(); }
            case "ACCOUNT_CREATE" -> createAccount(actor, payload);
            case "ACCOUNT_UPDATE" -> updateAccount(actor, payload);
            case "STUDENT_LIST" -> listStudents(actor, payload);
            case "STUDENT_CREATE" -> createStudent(actor, payload);
            case "STUDENT_UPDATE" -> updateStudent(actor, payload);
            case "MANAGED_ORGANISATIONS" -> {
                requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
                yield store.listManagedOrganisations();
            }
            default -> throw new BusinessException("UNSUPPORTED_ACTION:" + action);
        };
    }

    private Object verifyDossier(Session actor, JsonNode payload) throws Exception {
        String domain = switch (actor.role()) {
            case "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV" -> "CTSV";
            case "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO" -> "DAO_TAO";
            default -> throw new BusinessException("Vai trò hiện tại không có quyền xác minh hồ sơ.");
        };
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        VerificationRequest req = json.treeToValue(payload, VerificationRequest.class);
        if (req == null || blank(req.evidence())) {
            throw new IllegalArgumentException("Ghi rõ giấy tờ hoặc nội dung đã đối chiếu.");
        }
        if (!req.passed() && blank(req.reason())) {
            throw new IllegalArgumentException("Nhập nội dung cần sinh viên bổ sung.");
        }
        if ((req.reason() != null && req.reason().length() > 4000) || req.evidence().length() > 4000) {
            throw new IllegalArgumentException("Nhận xét và minh chứng tối đa 4.000 ký tự.");
        }
        store.verifyDossier(
                actor.accountId(),
                dossierId,
                domain,
                new VerificationDraft(
                        req.passed(),
                        req.reason() == null ? "" : req.reason().trim(),
                        req.evidence().trim(),
                        req.result(),
                        req.deadline(),
                        req.taskDeadline()
                )
        );
        return Map.of("message", req.passed() ? "Đã xác nhận hồ sơ đạt yêu cầu." : "Đã yêu cầu sinh viên bổ sung hồ sơ.");
    }

    private Object facultyReviewDossier(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "PHO_KHOA");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        String comment = optText(payload, "comment");
        if (blank(comment)) {
            throw new IllegalArgumentException("Nhập ý kiến rà soát chuyên môn của Khoa.");
        }
        if (comment.length() > 10000) {
            throw new IllegalArgumentException("Ý kiến rà soát tối đa 10.000 ký tự.");
        }
        store.reviewDossier(actor.accountId(), dossierId, comment.trim());
        return Map.of("message", "Đã ghi nhận bước Phó khoa rà soát hồ sơ.");
    }

    private Object assignAdvisor(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        long advisorAccountId = reqPositiveLong(payload, "advisorAccountId", "Giảng viên hướng dẫn");
        store.assignAdvisor(actor.accountId(), dossierId, advisorAccountId);
        return Map.of("message", "Đã phân công giảng viên hướng dẫn.");
    }

    private Object receiveDossier(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "GIAO_VU");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        store.receiveDossier(actor.accountId(), dossierId);
        return Map.of("message", "Đã xác nhận tiếp nhận hồ sơ.");
    }

    private Object listUnitContacts(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        return store.listUnitContacts(actor.accountId(), dossierId);
    }

    private Object decideByHostUnit(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        if (payload == null || !payload.has("accepted") || payload.get("accepted").isNull()) {
            throw new IllegalArgumentException("Thiếu thông tin phản hồi của đơn vị.");
        }
        boolean accepted = payload.get("accepted").asBoolean();
        String reason = optText(payload, "reason");
        if (!accepted && blank(reason)) {
            throw new IllegalArgumentException("Nhập lý do đơn vị chưa thể tiếp nhận.");
        }
        if (reason != null && reason.length() > 4000) {
            throw new IllegalArgumentException("Lý do tối đa 4.000 ký tự.");
        }
        Long managerId = payload.has("managerAccountId") && payload.get("managerAccountId").canConvertToLong()
                ? payload.get("managerAccountId").asLong() : null;
        Long instructorId = payload.has("instructorAccountId") && payload.get("instructorAccountId").canConvertToLong()
                ? payload.get("instructorAccountId").asLong() : null;
        LocalDate startDate = parseOptDate(payload, "startDate");
        LocalDate endDate = parseOptDate(payload, "endDate");
        String location = optText(payload, "location");
        String rules = optText(payload, "rules");
        if (accepted) {
            if (managerId == null || managerId <= 0 || instructorId == null || instructorId <= 0
                    || startDate == null || endDate == null
                    || endDate.isBefore(startDate) || blank(location) || blank(rules)) {
                throw new IllegalArgumentException("Khi nhận thực tập cần chọn quản lý, người hướng dẫn, thời gian, địa điểm và quy định.");
            }
            if (location.length() > 500 || rules.length() > 4000) {
                throw new IllegalArgumentException("Địa điểm tối đa 500 và quy định tối đa 4.000 ký tự.");
            }
        }
        store.decideByHostUnit(actor.accountId(), dossierId, new WorkflowStore.UnitDecisionDraft(
                accepted, reason == null ? "" : reason.trim(), managerId, instructorId,
                startDate, endDate, location == null ? "" : location.trim(), rules == null ? "" : rules.trim()));
        return Map.of("message", accepted
                ? "Đơn vị đã xác nhận tiếp nhận và phân công người phụ trách."
                : "Đơn vị từ chối; hồ sơ đã được trả về Khoa để xử lý.");
    }

    private static LocalDate parseOptDate(JsonNode payload, String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull()) return null;
        String raw = payload.get(key).asText("").trim();
        if (raw.isEmpty()) return null;
        try {
            return LocalDate.parse(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("Ngày không hợp lệ (" + key + "): cần định dạng yyyy-MM-dd.");
        }
    }

    private Object unitConfirm(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "DON_VI_THUC_TAP");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        String note = optText(payload, "note");
        return tracking.unitConfirmResult(actor.accountId(), dossierId, note == null ? "" : note.trim());
    }

    private Object trackingFacultyReview(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "PHO_KHOA");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        String comment = optText(payload, "comment");
        if (blank(comment)) {
            throw new IllegalArgumentException("Nhập ý kiến rà soát chuyên môn.");
        }
        tracking.facultyReviewResult(actor.accountId(), dossierId, comment.trim());
        return Map.of("message", "Đã ghi nhận ý kiến rà soát chuyên môn của Khoa.");
    }

    private Object trackingFacultyApprove(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "TRUONG_KHOA");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        if (payload == null || !payload.has("approve") || payload.get("approve").isNull()) {
            throw new IllegalArgumentException("Thiếu quyết định phê duyệt kết quả.");
        }
        boolean approve = payload.get("approve").asBoolean();
        String reason = optText(payload, "reason");
        if (!approve && blank(reason)) {
            throw new IllegalArgumentException("Nhập lý do khi trả lại kết quả thực tập.");
        }
        return tracking.facultyApproveResult(actor.accountId(), dossierId, approve, reason == null ? "" : reason.trim());
    }

    private Object trackingAcademicRecord(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        String note = optText(payload, "note");
        return tracking.academicRecordResult(actor.accountId(), dossierId, note == null ? "" : note.trim());
    }

    private Object saveRubricCriteria(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        long roundId = reqPositiveLong(payload, "roundId", "Mã đợt");
        JsonNode arr = payload == null ? null : payload.get("criteria");
        if (arr == null || !arr.isArray() || arr.isEmpty() || arr.size() > 20) {
            throw new IllegalArgumentException("Cần nhập từ 1 đến 20 tiêu chí chấm điểm.");
        }
        var clean = new ArrayList<TrackingStore.RubricCriterionDraft>();
        int idx = 1;
        for (JsonNode c : arr) {
            if (c == null || blank(optText(c, "name")) || !c.has("maxScore") || c.get("maxScore").isNull()
                    || !c.has("weight") || c.get("weight").isNull()) {
                throw new IllegalArgumentException("Mỗi tiêu chí cần tên, điểm tối đa và trọng số.");
            }
            String name = optText(c, "name").trim();
            if (name.length() > 200) throw new IllegalArgumentException("Tên tiêu chí tối đa 200 ký tự.");
            java.math.BigDecimal maxScore = parseDecimal(c.get("maxScore"), "Điểm tối đa");
            java.math.BigDecimal weight = parseDecimal(c.get("weight"), "Trọng số");
            if (maxScore.compareTo(java.math.BigDecimal.ZERO) <= 0 || maxScore.compareTo(new java.math.BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Điểm tối đa phải lớn hơn 0 và không quá 100.");
            }
            if (weight.compareTo(java.math.BigDecimal.ZERO) < 0 || weight.compareTo(new java.math.BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Trọng số mỗi tiêu chí phải từ 0 đến 100.");
            }
            int order = c.has("order") && c.get("order").canConvertToInt() ? c.get("order").asInt() : idx;
            clean.add(new TrackingStore.RubricCriterionDraft(name, maxScore, weight, order));
            idx++;
        }
        return tracking.saveRubricCriteria(actor.accountId(), roundId, clean);
    }

    private Object createSchedule(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        return tracking.createSchedule(actor.accountId(), dossierId, parseScheduleDraft(payload));
    }

    private Object updateSchedule(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long scheduleId = reqPositiveLong(payload, "scheduleId", "Mã lịch thực tập");
        return tracking.updateSchedule(actor.accountId(), scheduleId, parseScheduleDraft(payload));
    }

    private static TrackingStore.ScheduleDraft parseScheduleDraft(JsonNode payload) {
        LocalDate start = parseOptDate(payload, "startDate");
        LocalDate end = parseOptDate(payload, "endDate");
        String task = optText(payload, "task");
        if (start == null || end == null || blank(task)) {
            throw new IllegalArgumentException("Cần nhập ngày bắt đầu, ngày kết thúc và nhiệm vụ thực tập.");
        }
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("Ngày kết thúc mốc lịch không được trước ngày bắt đầu.");
        }
        String cleanTask = task.trim();
        if (cleanTask.length() > 500) throw new IllegalArgumentException("Nhiệm vụ tối đa 500 ký tự.");
        String deliverable = optText(payload, "expectedDeliverable");
        String cleanDeliverable = deliverable == null ? "" : deliverable.trim();
        if (cleanDeliverable.length() > 500) throw new IllegalArgumentException("Sản phẩm dự kiến tối đa 500 ký tự.");
        String status = optText(payload, "status");
        String cleanStatus = blank(status) ? "DU_KIEN" : status.trim();
        return new TrackingStore.ScheduleDraft(start, end, cleanTask, cleanDeliverable, cleanStatus);
    }

    private Object createLog(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "SINH_VIEN");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        return tracking.createLog(actor.accountId(), dossierId, parseLogDraft(payload, true));
    }

    private Object updateLog(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "SINH_VIEN");
        long logId = reqPositiveLong(payload, "logId", "Mã nhật ký");
        return tracking.updateLog(actor.accountId(), logId, parseLogDraft(payload, false));
    }

    private Object confirmLog(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN");
        long logId = reqPositiveLong(payload, "logId", "Mã nhật ký");
        String attendanceStatus = reqText(payload, "attendanceStatus", "Trạng thái chuyên cần");
        String comment = optText(payload, "comment");
        String cleanComment = comment == null ? "" : comment.trim();
        if (cleanComment.length() > 4000) throw new IllegalArgumentException("Nhận xét nhật ký tối đa 4.000 ký tự.");
        return tracking.confirmLog(actor.accountId(), logId, attendanceStatus, cleanComment);
    }

    private Object saveCommentSheet(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        String comment = optText(payload, "generalComment");
        if (blank(comment)) {
            throw new IllegalArgumentException("Nhập nội dung nhận xét thực tập (thái độ, kỹ năng, chất lượng công việc).");
        }
        String cleanComment = comment.trim();
        if (cleanComment.length() > 10000) throw new IllegalArgumentException("Nội dung nhận xét tối đa 10.000 ký tự.");
        boolean submit = payload != null && payload.path("submit").asBoolean(false);
        return tracking.saveCommentSheet(actor.accountId(), dossierId, cleanComment, submit);
    }

    private Object saveScoreSheet(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        JsonNode scoresNode = payload == null ? null : payload.get("scores");
        if (scoresNode == null || !scoresNode.isArray() || scoresNode.isEmpty()) {
            throw new IllegalArgumentException("Nhập điểm theo từng tiêu chí trước khi lưu phiếu chấm điểm.");
        }
        String comment = optText(payload, "generalComment");
        String cleanComment = comment == null ? "" : comment.trim();
        if (cleanComment.length() > 10000) throw new IllegalArgumentException("Nhận xét chung tối đa 10.000 ký tự.");
        boolean submit = payload.path("submit").asBoolean(false);
        var clean = new ArrayList<TrackingStore.ScoreLineDraft>();
        for (JsonNode line : scoresNode) {
            long criterionId = line != null && line.has("criterionId") && line.get("criterionId").canConvertToLong()
                    ? line.get("criterionId").asLong() : 0L;
            if (criterionId <= 0) {
                throw new IllegalArgumentException("Mỗi dòng điểm cần chọn tiêu chí hợp lệ.");
            }
            JsonNode scoreNode = line.get("score");
            if (scoreNode == null || scoreNode.isNull()
                    || (scoreNode.isTextual() && scoreNode.asText().trim().isEmpty())) {
                throw new IllegalArgumentException("Ô điểm không được để trống (nếu 0 điểm vui lòng nhập rõ số 0).");
            }
            java.math.BigDecimal score = parseDecimal(scoreNode, "Điểm tiêu chí");
            String lineComment = optText(line, "comment");
            String cleanLineComment = lineComment == null ? "" : lineComment.trim();
            if (cleanLineComment.length() > 4000) throw new IllegalArgumentException("Nhận xét tiêu chí tối đa 4.000 ký tự.");
            clean.add(new TrackingStore.ScoreLineDraft(criterionId, score, cleanLineComment));
        }
        return tracking.saveScoreSheet(actor.accountId(), dossierId, cleanComment, submit, clean);
    }

    private static TrackingStore.LogDraft parseLogDraft(JsonNode payload, boolean requireSchedule) {
        long scheduleId = payload != null && payload.has("scheduleId") && payload.get("scheduleId").canConvertToLong()
                ? payload.get("scheduleId").asLong() : 0L;
        if (requireSchedule && scheduleId <= 0) {
            throw new IllegalArgumentException("Cần chọn mốc lịch thực tập cho nhật ký.");
        }
        LocalDate date = parseOptDate(payload, "date");
        String content = optText(payload, "content");
        if (date == null || blank(content)) {
            throw new IllegalArgumentException("Cần nhập ngày và nội dung công việc thực tập.");
        }
        String cleanContent = content.trim();
        if (cleanContent.length() > 10000) throw new IllegalArgumentException("Nội dung nhật ký tối đa 10.000 ký tự.");
        String result = optText(payload, "result");
        String cleanResult = result == null ? "" : result.trim();
        if (cleanResult.length() > 10000) throw new IllegalArgumentException("Kết quả tối đa 10.000 ký tự.");
        String evidenceText = optText(payload, "evidence");
        String cleanEvidence = evidenceText == null ? "" : evidenceText.trim();
        if (cleanEvidence.length() > 1000) throw new IllegalArgumentException("Minh chứng tối đa 1.000 ký tự.");
        java.time.LocalDateTime checkIn = parseOptDateTime(payload, "checkIn");
        java.time.LocalDateTime checkOut = parseOptDateTime(payload, "checkOut");
        if (checkIn != null && checkOut != null && checkOut.isBefore(checkIn)) {
            throw new IllegalArgumentException("Giờ ra không được trước giờ vào.");
        }
        return new TrackingStore.LogDraft(scheduleId, date, cleanContent, cleanResult, checkIn, checkOut, cleanEvidence);
    }

    private static java.time.LocalDateTime parseOptDateTime(JsonNode payload, String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull()) return null;
        String raw = payload.get(key).asText("").trim();
        if (raw.isEmpty()) return null;
        try {
            return java.time.LocalDateTime.parse(raw.replace(' ', 'T'));
        } catch (Exception e) {
            throw new IllegalArgumentException("Thời điểm không hợp lệ (" + key + ").");
        }
    }

    private static java.math.BigDecimal parseDecimal(JsonNode node, String label) {
        if (node == null || node.isNull()) throw new IllegalArgumentException(label + " không được để trống.");
        try {
            String raw = node.isTextual() ? node.asText().trim() : node.asText();
            if (raw.isEmpty()) throw new IllegalArgumentException(label + " không được để trống.");
            return new java.math.BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " phải là số hợp lệ.");
        }
    }

    private Object creditClassView(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "BAN_GIAM_HIEU", "QUAN_TRI");
        String major = optText(payload, "major");
        String className = optText(payload, "className");
        return Map.of(
                "thresholds", store.listCreditThresholds(),
                "records", store.listStudentCredits(major, className)
        );
    }

    private Object saveCreditThreshold(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "PHO_PHONG_DAO_TAO");
        String major = reqText(payload, "major", "Ngành đào tạo");
        if (payload == null || !payload.has("requiredCredits") || payload.get("requiredCredits").isNull()
                || !payload.get("requiredCredits").canConvertToInt()) {
            throw new IllegalArgumentException("Ngưỡng tín chỉ phải là số nguyên dương.");
        }
        int required = payload.get("requiredCredits").asInt();
        return store.saveCreditThreshold(actor.accountId(), major, required);
    }

    private Object saveStudentCredit(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO");
        long studentId = reqPositiveLong(payload, "studentId", "Mã sinh viên");
        Integer credits = null;
        if (payload != null && payload.has("credits") && !payload.get("credits").isNull()) {
            JsonNode cNode = payload.get("credits");
            if (cNode.isTextual()) {
                String raw = cNode.asText().trim();
                if (!raw.isEmpty()) {
                    try {
                        credits = Integer.parseInt(raw);
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("Số tín chỉ tích lũy phải là số nguyên.");
                    }
                }
            } else if (cNode.isIntegralNumber()) {
                credits = cNode.asInt();
            } else {
                throw new IllegalArgumentException("Số tín chỉ tích lũy phải là số nguyên.");
            }
        }
        String note = optText(payload, "note");
        return store.saveStudentCredit(actor.accountId(), studentId, credits, note);
    }

    private Object verifyStudentCredit(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "PHO_PHONG_DAO_TAO");
        long studentId = reqPositiveLong(payload, "studentId", "Mã sinh viên");
        if (payload == null || !payload.has("approved") || payload.get("approved").isNull()) {
            throw new IllegalArgumentException("Thiếu quyết định xác minh tín chỉ.");
        }
        boolean approved = payload.get("approved").asBoolean();
        String reason = optText(payload, "reason");
        return store.verifyStudentCredit(actor.accountId(), studentId, approved, reason);
    }

    private Object creditHistory(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
                "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "BAN_GIAM_HIEU", "QUAN_TRI");
        long studentId = reqPositiveLong(payload, "studentId", "Mã sinh viên");
        return store.listCreditHistory(studentId);
    }

    private Object proposeCreditQualified(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO");
        if (payload == null || !payload.has("studentIds") || !payload.get("studentIds").isArray()
                || payload.get("studentIds").isEmpty()) {
            throw new IllegalArgumentException("Chọn ít nhất một sinh viên đã đạt và được xác minh tín chỉ.");
        }
        String note = optText(payload, "note");
        String cleanNote = (note == null || note.isBlank()) ? "Đề xuất xét sơ bộ từ danh sách đạt tín chỉ" : note.trim();
        var proposed = new ArrayList<Long>();
        for (JsonNode idNode : payload.get("studentIds")) {
            long studentId = idNode.asLong(0L);
            if (studentId <= 0) throw new IllegalArgumentException("Mã sinh viên không hợp lệ.");
            var state = store.pipeline().read(WorkflowPipeline.student(studentId));
            if (!"DAT".equals(state.get("creditResult")) || !"DA_XAC_MINH".equals(state.get("creditVerified"))) {
                throw new BusinessException("Chỉ sinh viên đã đạt và được Phó phòng Đào tạo xác minh tín chỉ mới được đề xuất xét sơ bộ.");
            }
            process.preliminary(actor.accountId(), studentId,
                    new Command("DE_XUAT", cleanNote, "Hồ sơ tín chỉ đã xác minh", "DAT", null, java.util.List.of(), Map.of()));
            proposed.add(studentId);
        }
        return Map.of("proposedStudentIds", proposed, "count", proposed.size());
    }

    private Object studentSubmissionCheck(Session actor) throws Exception {
        requireRole(actor, "SINH_VIEN");
        var student = store.listStudents(0).stream()
                .filter(s -> s.accountId() == actor.accountId())
                .findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy hồ sơ sinh viên."));
        try {
            WorkflowFlow.requireQualified(store, student.studentId());
            return Map.of("qualified", true, "reason", "");
        } catch (BusinessException e) {
            return Map.of("qualified", false, "reason", e.getMessage());
        }
    }

    private Object notificationsList(Session actor) throws Exception {
        var items = store.listNotifications(actor.accountId());
        long unread = items.stream().filter(n -> !n.read()).count();
        return Map.of("unreadCount", unread, "items", items);
    }

    private Object notificationsRead(Session actor, JsonNode payload) throws Exception {
        Long id = (payload != null && payload.has("notificationId") && !payload.get("notificationId").isNull())
                ? payload.get("notificationId").asLong() : null;
        store.markNotificationsRead(actor.accountId(), id);
        var items = store.listNotifications(actor.accountId());
        long unread = items.stream().filter(n -> !n.read()).count();
        return Map.of("unreadCount", unread, "items", items);
    }

    private static final Set<String> ALL_ROLES = Set.of(
            "SINH_VIEN", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO",
            "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU",
            "GIANG_VIEN_HUONG_DAN", "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP",
            "NGUOI_HUONG_DAN", "QUAN_TRI"
    );
    private static final Set<String> FACULTY_SCOPED_ROLES = Set.of(
            "SINH_VIEN", "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU"
    );
    private static final Set<String> UNIT_SCOPED_ROLES = Set.of(
            "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN"
    );

    private Object createAccount(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "QUAN_TRI");
        AccountDraft raw = json.treeToValue(payload, AccountDraft.class);
        AccountDraft clean = validateAndCleanAccount(raw, true, "HOAT_DONG");
        return store.createManagedAccount(clean);
    }

    private Object updateAccount(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "QUAN_TRI");
        long id = reqPositiveLong(payload, "id", "Mã tài khoản");
        com.fasterxml.jackson.databind.node.ObjectNode copy = payload.deepCopy();
        copy.remove("id");
        AccountDraft raw = json.treeToValue(copy, AccountDraft.class);
        String status = raw == null || blank(raw.status()) ? "HOAT_DONG" : raw.status().trim();
        if (!List.of("HOAT_DONG", "BI_KHOA").contains(status)) {
            throw new IllegalArgumentException("Trạng thái tài khoản không hợp lệ.");
        }
        if (actor.accountId() == id && "BI_KHOA".equals(status)) {
            throw new BusinessException("Không thể tự khóa tài khoản đang đăng nhập.");
        }
        AccountDraft clean = validateAndCleanAccount(raw, false, status);
        return store.updateManagedAccount(id, clean);
    }

    private Object listStudents(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        String q = optText(payload, "q");
        long requestedFaculty = payload != null && payload.has("facultyId") && !payload.get("facultyId").isNull()
                ? payload.get("facultyId").asLong(0L) : 0L;
        long faculty = store.scopedFaculty(actor.accountId(), requestedFaculty);
        return store.listStudentProfiles(q, faculty <= 0 ? null : faculty);
    }

    private Object createStudent(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        StudentDraft raw = json.treeToValue(payload, StudentDraft.class);
        StudentDraft clean = validateAndCleanStudent(raw, true);
        store.requireFacultyScope(actor.accountId(), clean.facultyId());
        return store.createStudentProfile(clean);
    }

    private Object updateStudent(Session actor, JsonNode payload) throws Exception {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI");
        long id = reqPositiveLong(payload, "id", "Mã sinh viên");
        com.fasterxml.jackson.databind.node.ObjectNode copy = payload.deepCopy();
        copy.remove("id");
        StudentDraft raw = json.treeToValue(copy, StudentDraft.class);
        StudentDraft clean = validateAndCleanStudent(raw, false);
        StudentProfile old = store.listStudentProfiles("", null).stream()
                .filter(s -> s.id() == id)
                .findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy sinh viên."));
        store.requireFacultyScope(actor.accountId(), old.facultyId());
        store.requireFacultyScope(actor.accountId(), clean.facultyId());
        return store.updateStudentProfile(id, clean);
    }

    private AccountDraft validateAndCleanAccount(AccountDraft d, boolean creating, String status) throws Exception {
        if (d == null || blank(d.username()) || blank(d.fullName()) || blank(d.email()) || blank(d.role())) {
            throw new IllegalArgumentException("Thiếu tên đăng nhập, họ tên, email hoặc vai trò.");
        }
        String username = d.username().trim();
        String fullName = d.fullName().trim();
        String email = d.email().trim();
        String role = d.role().trim();
        if (username.length() > 100 || fullName.length() > 150 || email.length() > 200) {
            throw new IllegalArgumentException("Độ dài tên đăng nhập, họ tên hoặc email vượt giới hạn.");
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Email không đúng định dạng.");
        }
        if (!ALL_ROLES.contains(role)) {
            throw new IllegalArgumentException("Vai trò không hợp lệ.");
        }
        if (FACULTY_SCOPED_ROLES.contains(role) && d.facultyId() == null) {
            throw new IllegalArgumentException("Vai trò này cần được gắn phạm vi Khoa.");
        }
        if (UNIT_SCOPED_ROLES.contains(role) && d.internshipUnitId() == null) {
            throw new IllegalArgumentException("Vai trò này cần được gắn phạm vi đơn vị thực tập.");
        }
        if (d.facultyId() != null && d.internshipUnitId() != null) {
            throw new IllegalArgumentException("Một vai trò chỉ được gắn một phạm vi.");
        }
        if (creating || !blank(d.password())) {
            Passwords.validate(d.password() == null ? null : d.password().toCharArray());
        }
        if (d.facultyId() != null && store.listDepartments().stream().noneMatch(f -> f.id() == d.facultyId())) {
            throw new IllegalArgumentException("Phạm vi khoa không tồn tại hoặc đã ngừng hoạt động.");
        }
        if (d.internshipUnitId() != null && store.listManagedOrganisations().stream()
                .noneMatch(u -> u.id() == d.internshipUnitId() && "HOAT_DONG".equals(u.status()))) {
            throw new IllegalArgumentException("Phạm vi đơn vị thực tập không tồn tại hoặc đã ngừng hoạt động.");
        }
        return new AccountDraft(username, d.password(), fullName, email, role, d.facultyId(), d.internshipUnitId(), status);
    }

    private StudentDraft validateAndCleanStudent(StudentDraft d, boolean creating) throws Exception {
        if (d == null || blank(d.fullName()) || blank(d.email()) || blank(d.studentCode())
                || blank(d.className()) || blank(d.major()) || d.facultyId() <= 0 || d.birthDate() == null) {
            throw new IllegalArgumentException("Thiếu họ tên, email, mã sinh viên, khoa, lớp, ngành hoặc ngày sinh.");
        }
        String studentCode = d.studentCode().trim();
        String className = d.className().trim();
        String major = d.major().trim();
        String fullName = d.fullName().trim();
        String email = d.email().trim();
        String username = d.username() == null ? "" : d.username().trim();
        String studyStatus = blank(d.studyStatus()) ? "DANG_HOC" : d.studyStatus().trim();
        if (studentCode.length() > 30 || className.length() > 50 || major.length() > 100
                || fullName.length() > 150 || email.length() > 200) {
            throw new IllegalArgumentException("Thông tin sinh viên vượt quá giới hạn độ dài.");
        }
        if (!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new IllegalArgumentException("Email không đúng định dạng.");
        }
        if (d.birthDate().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày sinh không thể ở tương lai.");
        }
        if (!List.of("DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP").contains(studyStatus)) {
            throw new IllegalArgumentException("Trạng thái học tập không hợp lệ.");
        }
        if (creating && (username.isEmpty() || username.length() > 100)) {
            throw new IllegalArgumentException("Tên đăng nhập sinh viên không hợp lệ.");
        }
        if (creating || !blank(d.password())) {
            Passwords.validate(d.password() == null ? null : d.password().toCharArray());
        }
        if (store.listDepartments().stream().noneMatch(f -> f.id() == d.facultyId())) {
            throw new IllegalArgumentException("Khoa không tồn tại hoặc đã ngừng hoạt động.");
        }
        return new StudentDraft(username, d.password(), fullName, email, studentCode,
                d.facultyId(), className, major, d.birthDate(), studyStatus);
    }

    private Command parseCommand(JsonNode payload) throws Exception {
        JsonNode cmdNode = (payload != null && payload.has("command") && !payload.get("command").isNull())
                ? payload.get("command") : payload;
        if (cmdNode == null || cmdNode.isNull()) {
            throw new IllegalArgumentException("Thiếu dữ liệu thao tác quy trình.");
        }
        return json.treeToValue(cmdNode, Command.class);
    }

    private static void requireRole(Session actor, String... allowed) throws BusinessException {
        if (!Set.of(allowed).contains(actor.role())) {
            throw new BusinessException("Vai trò hiện tại không có quyền thực hiện thao tác này.");
        }
    }

    private static String reqText(JsonNode p, String field, String label) {
        String val = optText(p, field);
        if (blank(val)) {
            throw new IllegalArgumentException("Thiếu " + label + ".");
        }
        return val.trim();
    }

    private static String optText(JsonNode p, String field) {
        if (p == null || !p.has(field) || p.get(field).isNull()) return null;
        return p.get(field).asText();
    }

    private static long reqPositiveLong(JsonNode p, String field, String label) {
        if (p == null || !p.has(field) || p.get(field).isNull()) {
            throw new IllegalArgumentException("Thiếu " + label + ".");
        }
        long v = p.get(field).asLong(0L);
        if (v <= 0) {
            throw new IllegalArgumentException(label + " phải là số dương.");
        }
        return v;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
