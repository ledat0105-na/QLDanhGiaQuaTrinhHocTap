package vn.quanlythuctap.server.duyetcongbo;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.controller.AuthApiController;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalStore.*;
import vn.quanlythuctap.server.socket.*;

/** Socket Controller cho phân hệ Duyệt & Công bố bảng điểm (TRA-01, TRA-02, TRA-03). */
@SocketEndpoint("/api/duyet-cong-bo")
public final class GradeApprovalController {
    public record SubmitRequest(long classId, List<GradeComponent> components,
                                List<StudentScoreInput> rows, String note) {}
    public record NoteRequest(String note) {}
    public record ReturnRequest(String reason) {}

    private final GradeApprovalStore store;
    private final InternshipController sessions;

    public GradeApprovalController(GradeApprovalStore store, InternshipController sessions) {
        this.store = store;
        this.sessions = sessions;
    }

    // ==================== TRA-01: HÀNG CHỜ DUYỆT, DUYỆT & TRẢ LẠI ====================

    @SocketRoute(operation = "READ", value = "/hang-cho")
    public List<GradeSheetSummary> queue(
            @SocketToken String token,
            @SocketParam(value = "status", required = false, defaultValue = "ALL") String status,
            @SocketParam(value = "semesterId", required = false) Long semesterId,
            @SocketParam(value = "classId", required = false) Long classId)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listSheets(session.accountId(), session.role(), status, semesterId, classId);
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/{sheetId}")
    public GradeSheetDetail detail(
            @SocketToken String token,
            @SocketPath("sheetId") long sheetId)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.getSheetDetail(session.accountId(), session.role(), sheetId);
    }

    @SocketRoute(operation = "CREATE", value = "/bang-diem/gui-duyet")
    public GradeSheetDetail submitForApproval(
            @SocketToken String token,
            @SocketBody SubmitRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "GIANG_VIEN_HUONG_DAN");
        if (request == null || request.classId() <= 0) {
            throw badRequest("Cần chọn lớp học phần hợp lệ để gửi duyệt.");
        }
        String note = request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú tối đa 4.000 ký tự.");
        return store.submitForApproval(session.accountId(), session.role(),
                new SubmitSheetDraft(request.classId(), request.components(), request.rows(), note));
    }

    @SocketRoute(operation = "CREATE", value = "/bang-diem/{sheetId}/duyet")
    public GradeSheetDetail approve(
            @SocketToken String token,
            @SocketPath("sheetId") long sheetId,
            @SocketBody(required = false) NoteRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú duyệt tối đa 4.000 ký tự.");
        return store.approveSheet(session.accountId(), session.role(), sheetId, note);
    }

    @SocketRoute(operation = "CREATE", value = "/bang-diem/{sheetId}/tra-lai")
    public GradeSheetDetail returnSheet(
            @SocketToken String token,
            @SocketPath("sheetId") long sheetId,
            @SocketBody(required = false) ReturnRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw badRequest("Khi trả lại bảng điểm bắt buộc phải nhập lý do.");
        }
        String reason = request.reason().trim();
        if (reason.length() > 4000) throw badRequest("Lý do trả lại tối đa 4.000 ký tự.");
        return store.returnSheet(session.accountId(), session.role(), sheetId, reason);
    }

    // ==================== TRA-02: CÔNG BỐ, PHIÊN BẢN & LỊCH SỬ ====================

    @SocketRoute(operation = "CREATE", value = "/bang-diem/{sheetId}/cong-bo")
    public GradeSheetDetail publish(
            @SocketToken String token,
            @SocketPath("sheetId") long sheetId,
            @SocketBody(required = false) NoteRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú công bố tối đa 4.000 ký tự.");
        return store.publishSheet(session.accountId(), session.role(), sheetId, note);
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/{sheetId}/lich-su")
    public List<GradeHistoryEntry> sheetHistory(
            @SocketToken String token,
            @SocketPath("sheetId") long sheetId)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listSheetHistory(session.accountId(), session.role(), sheetId);
    }

    @SocketRoute(operation = "READ", value = "/lop/{classId}/lich-su")
    public List<GradeHistoryEntry> classHistory(
            @SocketToken String token,
            @SocketPath("classId") long classId)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listClassHistory(session.accountId(), session.role(), classId);
    }

    @SocketRoute(operation = "READ", value = "/cong-bo")
    public List<GradeSheetDetail> publishedSheets(
            @SocketToken String token,
            @SocketParam(value = "semesterId", required = false) Long semesterId,
            @SocketParam(value = "classId", required = false) Long classId)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listPublishedSheets(session.accountId(), session.role(), semesterId, classId);
    }

    @SocketRoute(operation = "READ", value = "/sinh-vien/ket-qua")
    public List<StudentPublishedGrade> studentPublishedGrades(@SocketToken String token)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "SINH_VIEN");
        return store.listStudentPublishedGrades(session.accountId());
    }

    // ==================== TRA-03: THỐNG KÊ THEO LỚP, HỌC KỲ ====================

    @SocketRoute(operation = "READ", value = "/thong-ke")
    public StatisticsReport statistics(
            @SocketToken String token,
            @SocketParam(value = "semesterId", required = false) Long semesterId,
            @SocketParam(value = "classId", required = false) Long classId,
            @SocketParam(value = "passThreshold", required = false) BigDecimal passThreshold)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        if (passThreshold != null && (passThreshold.compareTo(BigDecimal.ZERO) < 0
                || passThreshold.compareTo(BigDecimal.TEN) > 0)) {
            throw badRequest("Ngưỡng đạt phải nằm trong khoảng từ 0 đến 10.");
        }
        return store.getStatistics(session.accountId(), session.role(), semesterId, classId, passThreshold);
    }

    private Session current(String token) throws SQLException {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }

    private static void requireRole(Session session, String... roles) {
        for (String r : roles) if (r.equals(session.role())) return;
        throw SocketFailure.forbidden("Vai trò hiện tại không có quyền thực hiện thao tác này.");
    }

    private static SocketFailure badRequest(String message) {
        return SocketFailure.badRequest(message);
    }
}
