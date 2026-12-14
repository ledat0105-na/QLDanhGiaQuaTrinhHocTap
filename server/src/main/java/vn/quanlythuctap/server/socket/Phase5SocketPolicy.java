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
