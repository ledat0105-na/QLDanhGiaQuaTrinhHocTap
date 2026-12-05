package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.controller.WorkflowApiController.VerificationRequest;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowFlow;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowPipeline.Command;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.util.ArrayList;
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
