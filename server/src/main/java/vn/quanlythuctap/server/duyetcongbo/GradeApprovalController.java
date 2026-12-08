package vn.quanlythuctap.server.duyetcongbo;

import java.math.BigDecimal;
import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalStore.*;

/** REST API cho phân hệ Duyệt & Công bố bảng điểm (TRA-01, TRA-02, TRA-03 - Trương Văn Trà). */
@RestController
@RequestMapping("/api/duyet-cong-bo")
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

    @GetMapping("/hang-cho")
    public List<GradeSheetSummary> queue(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(required = false) Long semesterId,
            @RequestParam(required = false) Long classId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listSheets(session.accountId(), session.role(), status, semesterId, classId);
    }

    @GetMapping("/bang-diem/{sheetId}")
    public GradeSheetDetail detail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long sheetId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.getSheetDetail(session.accountId(), session.role(), sheetId);
    }

    @PostMapping("/bang-diem/gui-duyet")
    public GradeSheetDetail submitForApproval(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody SubmitRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "GIANG_VIEN_HUONG_DAN");
        if (request == null || request.classId() <= 0) {
            throw badRequest("Cần chọn lớp học phần hợp lệ để gửi duyệt.");
        }
        String note = request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú tối đa 4.000 ký tự.");
        return store.submitForApproval(session.accountId(), session.role(),
                new SubmitSheetDraft(request.classId(), request.components(), request.rows(), note));
    }

    @PostMapping("/bang-diem/{sheetId}/duyet")
    public GradeSheetDetail approve(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long sheetId,
            @RequestBody(required = false) NoteRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú duyệt tối đa 4.000 ký tự.");
        return store.approveSheet(session.accountId(), session.role(), sheetId, note);
    }

    @PostMapping("/bang-diem/{sheetId}/tra-lai")
    public GradeSheetDetail returnSheet(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long sheetId,
            @RequestBody(required = false) ReturnRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw badRequest("Khi trả lại bảng điểm bắt buộc phải nhập lý do.");
        }
        String reason = request.reason().trim();
        if (reason.length() > 4000) throw badRequest("Lý do trả lại tối đa 4.000 ký tự.");
        return store.returnSheet(session.accountId(), session.role(), sheetId, reason);
    }

    // ==================== TRA-02: CÔNG BỐ, PHIÊN BẢN & LỊCH SỬ ====================

    @PostMapping("/bang-diem/{sheetId}/cong-bo")
    public GradeSheetDetail publish(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long sheetId,
            @RequestBody(required = false) NoteRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");
        String note = request == null || request.note() == null ? "" : request.note().trim();
        if (note.length() > 4000) throw badRequest("Ghi chú công bố tối đa 4.000 ký tự.");
        return store.publishSheet(session.accountId(), session.role(), sheetId, note);
    }

    @GetMapping("/bang-diem/{sheetId}/lich-su")
    public List<GradeHistoryEntry> sheetHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long sheetId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listSheetHistory(session.accountId(), session.role(), sheetId);
    }

    @GetMapping("/lop/{classId}/lich-su")
    public List<GradeHistoryEntry> classHistory(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long classId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listClassHistory(session.accountId(), session.role(), classId);
    }

    @GetMapping("/cong-bo")
    public List<GradeSheetDetail> publishedSheets(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) Long semesterId,
            @RequestParam(required = false) Long classId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        return store.listPublishedSheets(session.accountId(), session.role(), semesterId, classId);
    }

    @GetMapping("/sinh-vien/ket-qua")
    public List<StudentPublishedGrade> studentPublishedGrades(
            @RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "SINH_VIEN");
        return store.listStudentPublishedGrades(session.accountId());
    }

    // ==================== TRA-03: THỐNG KÊ THEO LỚP, HỌC KỲ ====================

    @GetMapping("/thong-ke")
    public StatisticsReport statistics(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) Long semesterId,
            @RequestParam(required = false) Long classId,
            @RequestParam(required = false) BigDecimal passThreshold)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireRole(session, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI");
        if (passThreshold != null && (passThreshold.compareTo(BigDecimal.ZERO) < 0
                || passThreshold.compareTo(BigDecimal.TEN) > 0)) {
            throw badRequest("Ngưỡng đạt phải nằm trong khoảng từ 0 đến 10.");
        }
        return store.getStatistics(session.accountId(), session.role(), semesterId, classId, passThreshold);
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
        for (String r : roles) if (r.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò hiện tại không có quyền thực hiện thao tác này.");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
