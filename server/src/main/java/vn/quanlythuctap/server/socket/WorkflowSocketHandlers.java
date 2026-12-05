package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.controller.WorkflowApiController.VerificationRequest;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowPipeline.Command;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore;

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
