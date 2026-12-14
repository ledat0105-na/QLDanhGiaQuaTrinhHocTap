package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Shared socket-layer authorization and input-validation policy for Phase 5 actions.
 * Mirrors controller-only checks in {@code WorkflowApiController} and {@code TrackingApiController}
 * without modifying REST controllers or duplicating store/service business logic.
 * Documented in {@code docs/PHASE5_COVERAGE.md} under "Kiểm tra quyền lặp lại ở socket".
 */
final class Phase5SocketPolicy {
    private Phase5SocketPolicy() {}

    // --- Step 2.1: Advisor listing & assignment ---

    static void requireCanListAdvisors(Session actor) throws BusinessException {
        requireRole(actor, "SINH_VIEN", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO",
                "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
    }

    record AssignAdvisorInput(long dossierId, long advisorAccountId) {}

    static AssignAdvisorInput validateAssignAdvisor(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "TRUONG_KHOA", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        long advisorAccountId = reqPositiveLong(payload, "advisorAccountId", "Giảng viên hướng dẫn");
        return new AssignAdvisorInput(dossierId, advisorAccountId);
    }

    // --- Step 2.2: Dossier intake ---

    static long validateIntake(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "GIAO_VU");
        return reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
    }

    // --- Step 2.3: Host unit contacts & decision ---

    static long validateUnitContacts(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN", "NGUOI_QUAN_LY_THUC_TAP");
        return reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
    }

    record UnitDecisionInput(long dossierId, vn.quanlythuctap.server.model.WorkflowStore.UnitDecisionDraft draft) {}

    static UnitDecisionInput validateUnitDecision(Session actor, JsonNode payload) throws BusinessException {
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
        var draft = new vn.quanlythuctap.server.model.WorkflowStore.UnitDecisionDraft(
                accepted, reason == null ? "" : reason.trim(), managerId, instructorId,
                startDate, endDate, location == null ? "" : location.trim(), rules == null ? "" : rules.trim());
        return new UnitDecisionInput(dossierId, draft);
    }

    // --- Step 2.4: Rubric criteria ---

    record CriteriaSaveInput(long roundId, java.util.List<vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterionDraft> criteria) {}

    static CriteriaSaveInput validateCriteriaSave(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
        long roundId = reqPositiveLong(payload, "roundId", "Mã đợt");
        JsonNode arr = payload == null ? null : payload.get("criteria");
        if (arr == null || !arr.isArray() || arr.isEmpty() || arr.size() > 20) {
            throw new IllegalArgumentException("Cần nhập từ 1 đến 20 tiêu chí chấm điểm.");
        }
        var clean = new java.util.ArrayList<vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterionDraft>();
        int idx = 1;
        for (JsonNode c : arr) {
            if (c == null || blank(optText(c, "name")) || !c.has("maxScore") || c.get("maxScore").isNull()
                    || !c.has("weight") || c.get("weight").isNull()) {
                throw new IllegalArgumentException("Mỗi tiêu chí cần tên, điểm tối đa và trọng số.");
            }
            String name = optText(c, "name").trim();
            if (name.length() > 200) throw new IllegalArgumentException("Tên tiêu chí tối đa 200 ký tự.");
            BigDecimal maxScore = parseDecimal(c.get("maxScore"), "Điểm tối đa");
            BigDecimal weight = parseDecimal(c.get("weight"), "Trọng số");
            if (maxScore.compareTo(BigDecimal.ZERO) <= 0 || maxScore.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Điểm tối đa phải lớn hơn 0 và không quá 100.");
            }
            if (weight.compareTo(BigDecimal.ZERO) < 0 || weight.compareTo(new BigDecimal("100")) > 0) {
                throw new IllegalArgumentException("Trọng số mỗi tiêu chí phải từ 0 đến 100.");
            }
            int order = c.has("order") && c.get("order").canConvertToInt() ? c.get("order").asInt() : idx;
            clean.add(new vn.quanlythuctap.server.theodoi.TrackingStore.RubricCriterionDraft(name, maxScore, weight, order));
            idx++;
        }
        return new CriteriaSaveInput(roundId, clean);
    }

    // --- Step 2.5: Internship schedules ---

    record ScheduleCreateInput(long dossierId, vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft draft) {}
    record ScheduleUpdateInput(long scheduleId, vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft draft) {}

    static ScheduleCreateInput validateScheduleCreate(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long dossierId = reqPositiveLong(payload, "dossierId", "Mã hồ sơ");
        return new ScheduleCreateInput(dossierId, parseScheduleDraft(payload));
    }

    static ScheduleUpdateInput validateScheduleUpdate(Session actor, JsonNode payload) throws BusinessException {
        requireRole(actor, "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP",
                "GIANG_VIEN_HUONG_DAN", "QUAN_TRI");
        long scheduleId = reqPositiveLong(payload, "scheduleId", "Mã lịch thực tập");
        return new ScheduleUpdateInput(scheduleId, parseScheduleDraft(payload));
    }

    private static vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft parseScheduleDraft(JsonNode payload) {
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
        return new vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft(start, end, cleanTask, cleanDeliverable, cleanStatus);
    }

    // --- Shared primitives ---

    static void requireRole(Session actor, String... allowed) throws BusinessException {
        if (actor == null || actor.role() == null) {
            throw new BusinessException("Phiên đăng nhập không hợp lệ.");
        }
        for (String r : allowed) {
            if (r.equals(actor.role())) return;
        }
        throw new BusinessException("Vai trò hiện tại không có quyền thực hiện thao tác này.");
    }

    static long reqPositiveLong(JsonNode payload, String key, String label) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull() || !payload.get(key).canConvertToLong()) {
            throw new IllegalArgumentException(label + " không hợp lệ.");
        }
        long val = payload.get(key).asLong();
        if (val <= 0) throw new IllegalArgumentException(label + " phải lớn hơn 0.");
        return val;
    }

    static String reqText(JsonNode payload, String key, String label) {
        String val = optText(payload, key);
        if (blank(val)) throw new IllegalArgumentException(label + " không được để trống.");
        return val.trim();
    }

    static String optText(JsonNode payload, String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull()) return null;
        return payload.get(key).asText();
    }

    static boolean blank(String s) {
        return s == null || s.trim().isEmpty();
    }

    static LocalDate parseOptDate(JsonNode payload, String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull()) return null;
        String raw = payload.get(key).asText("").trim();
        if (raw.isEmpty()) return null;
        try {
            return LocalDate.parse(raw);
        } catch (Exception e) {
            throw new IllegalArgumentException("Ngày không hợp lệ (" + key + "): cần định dạng yyyy-MM-dd.");
        }
    }

    static LocalDateTime parseOptDateTime(JsonNode payload, String key) {
        if (payload == null || !payload.has(key) || payload.get(key).isNull()) return null;
        String raw = payload.get(key).asText("").trim();
        if (raw.isEmpty()) return null;
        try {
            return LocalDateTime.parse(raw.replace(' ', 'T'));
        } catch (Exception e) {
            throw new IllegalArgumentException("Thời điểm không hợp lệ (" + key + ").");
        }
    }

    static BigDecimal parseDecimal(JsonNode node, String label) {
        if (node == null || node.isNull()) throw new IllegalArgumentException(label + " không được để trống.");
        try {
            String raw = node.isTextual() ? node.asText().trim() : node.asText();
            if (raw.isEmpty()) throw new IllegalArgumentException(label + " không được để trống.");
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(label + " phải là số hợp lệ.");
        }
    }
}
