package vn.quanlythuctap.server.theodoi;

import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowIntegrity;
import vn.quanlythuctap.server.theodoi.MysqlTrackingDao.DossierContext;
import vn.quanlythuctap.server.theodoi.TrackingStore.DossierLogsView;
import vn.quanlythuctap.server.theodoi.TrackingStore.LogDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.LogItem;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.ScheduleItem;

/**
 * Bounded context DAO cho lịch biểu thực tập, nhật ký hằng ngày và xác nhận chuyên cần (TD-01).
 * Tách từ {@link MysqlTrackingDao}, giữ nguyên toàn bộ quy tắc nghiệp vụ và SQL giao dịch.
 */
final class MysqlTrackingScheduleLogDao {
    private final MysqlTrackingDao parent;

    MysqlTrackingScheduleLogDao(MysqlTrackingDao parent) {
        this.parent = parent;
    }

    List<ScheduleItem> listSchedules(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        try (var c = parent.open()) {
            DossierContext ctx = parent.loadDossier(c, dossierId, false);
            parent.requireCanView(c, actorAccountId, ctx);
            return fetchSchedules(c, dossierId, LocalDate.now());
        }
    }

    ScheduleItem createSchedule(long actorAccountId, long dossierId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanManageSchedule(c, actorAccountId, ctx);
            WorkflowIntegrity.editable(parent.workflow(), c, ctx.dossierId());
            long outlineId = requireConfirmedOutline(c, dossierId);
            validateScheduleDates(ctx, draft.startDate(), draft.endDate());
            String status = draft.status() == null || draft.status().isBlank() ? "DU_KIEN" : draft.status();
            if (!TrackingCalculations.VALID_SCHEDULE_STATUS.contains(status)) {
                throw new BusinessException("Trạng thái mốc lịch không hợp lệ.");
            }
            long id;
            try (var p = c.prepareStatement("""
                INSERT INTO lich_bieu_thuc_tap (id_de_cuong, tu_ngay, den_ngay, nhiem_vu, san_pham_du_kien, trang_thai)
                VALUES (?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
                p.setLong(1, outlineId);
                p.setDate(2, Date.valueOf(draft.startDate()));
                p.setDate(3, Date.valueOf(draft.endDate()));
                p.setString(4, draft.task());
                p.setString(5, draft.expectedDeliverable());
                p.setString(6, status);
                p.executeUpdate();
                try (var keys = p.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã lịch biểu.");
                    id = keys.getLong(1);
                }
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "LICH_BIEU", "TAO_LICH_BIEU", "", status, draft.task());
            return new ScheduleItem(id, dossierId, outlineId, draft.startDate(), draft.endDate(),
                    draft.task(), draft.expectedDeliverable(), status,
                    TrackingCalculations.isOverdue(draft.endDate(), status, LocalDate.now()));
        });
    }

    ScheduleItem updateSchedule(long actorAccountId, long scheduleId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            long dossierId, outlineId;
            String oldStatus;
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT dc.id_ho_so, l.id_de_cuong, l.trang_thai
                FROM lich_bieu_thuc_tap l
                JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
                WHERE l.id_lich = ? FOR UPDATE
                """, scheduleId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy mốc lịch biểu.");
                dossierId = r.getLong(1);
                outlineId = r.getLong(2);
                oldStatus = r.getString(3);
            }
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanManageSchedule(c, actorAccountId, ctx);
            validateScheduleDates(ctx, draft.startDate(), draft.endDate());
            String status = draft.status() == null || draft.status().isBlank() ? oldStatus : draft.status();
            if (!TrackingCalculations.VALID_SCHEDULE_STATUS.contains(status)) {
                throw new BusinessException("Trạng thái mốc lịch không hợp lệ.");
            }
            try (var p = MysqlTrackingDao.stmt(c, """
                UPDATE lich_bieu_thuc_tap
                SET tu_ngay=?, den_ngay=?, nhiem_vu=?, san_pham_du_kien=?, trang_thai=?
                WHERE id_lich=?
                """, Date.valueOf(draft.startDate()), Date.valueOf(draft.endDate()),
                    draft.task(), draft.expectedDeliverable(), status, scheduleId)) {
                p.executeUpdate();
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "LICH_BIEU", "CAP_NHAT_LICH_BIEU",
                    oldStatus, status, draft.task());
            return new ScheduleItem(scheduleId, dossierId, outlineId, draft.startDate(), draft.endDate(),
                    draft.task(), draft.expectedDeliverable(), status,
                    TrackingCalculations.isOverdue(draft.endDate(), status, LocalDate.now()));
        });
    }

    DossierLogsView listLogsAndAttendance(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = parent.open()) {
            DossierContext ctx = parent.loadDossier(c, dossierId, false);
            parent.requireCanView(c, actorAccountId, ctx);
            List<LogItem> logs = fetchLogs(c, dossierId);
            return new DossierLogsView(logs, TrackingCalculations.summarizeAttendance(logs));
        }
    }

    LogItem createLog(long actorAccountId, long dossierId, LogDraft draft)
            throws SQLException, BusinessException {
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(parent.workflow(), c, dossierId);
            if (ctx.studentAccountId() != actorAccountId) {
                throw new BusinessException("Chỉ sinh viên sở hữu hồ sơ mới được ghi nhật ký thực tập.");
            }
            LocalDate schStart, schEnd;
            String schTask;
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT l.tu_ngay, l.den_ngay, l.nhiem_vu
                FROM lich_bieu_thuc_tap l
                JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
                WHERE l.id_lich = ? AND dc.id_ho_so = ? FOR UPDATE
                """, draft.scheduleId(), dossierId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Mục lịch biểu không thuộc hồ sơ này.");
                schStart = r.getDate(1).toLocalDate();
                schEnd = r.getDate(2).toLocalDate();
                schTask = r.getString(3);
            }
            validateLogRange(schStart, schEnd, draft);
            long id;
            try (var p = c.prepareStatement("""
                INSERT INTO nhat_ky_va_chuyen_can
                  (id_lich, id_nguoi_xac_nhan, ngay, noi_dung, ket_qua, trang_thai_chuyen_can,
                   gio_vao, gio_ra, minh_chung, nhan_xet, thoi_gian_xac_nhan)
                VALUES (?, NULL, ?, ?, ?, 'CHO_XAC_NHAN', ?, ?, ?, '', NULL)
                """, Statement.RETURN_GENERATED_KEYS)) {
                p.setLong(1, draft.scheduleId());
                p.setDate(2, Date.valueOf(draft.date()));
                p.setString(3, draft.content());
                p.setString(4, draft.result());
                if (draft.checkIn() == null) p.setNull(5, Types.TIMESTAMP); else p.setTimestamp(5, Timestamp.valueOf(draft.checkIn()));
                if (draft.checkOut() == null) p.setNull(6, Types.TIMESTAMP); else p.setTimestamp(6, Timestamp.valueOf(draft.checkOut()));
                p.setString(7, draft.evidence());
                try {
                    p.executeUpdate();
                } catch (SQLIntegrityConstraintViolationException e) {
                    if (e.getErrorCode() == 1062) {
                        throw new BusinessException("Đã có nhật ký cho mục lịch này trong ngày " + draft.date() + ". Hãy chỉnh sửa bản ghi hiện có.");
                    }
                    throw e;
                }
                try (var keys = p.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã nhật ký.");
                    id = keys.getLong(1);
                }
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "GHI_NHAT_KY",
                    "", "CHO_XAC_NHAN", "Ngày " + draft.date());
            return new LogItem(id, dossierId, draft.scheduleId(), schTask, draft.date(), draft.content(),
                    draft.result(), "CHO_XAC_NHAN", draft.checkIn(), draft.checkOut(),
                    draft.evidence(), "", null, "", null);
        });
    }

    LogItem updateLog(long actorAccountId, long logId, LogDraft draft) throws SQLException, BusinessException {
        return parent.inTx(c -> {
            long dossierId, scheduleId;
            LocalDate date, schStart, schEnd;
            String oldStatus, schTask;
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT dc.id_ho_so, n.id_lich, n.ngay, n.trang_thai_chuyen_can, l.tu_ngay, l.den_ngay, l.nhiem_vu
                FROM nhat_ky_va_chuyen_can n
                JOIN lich_bieu_thuc_tap l ON l.id_lich = n.id_lich
                JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
                WHERE n.id_nhat_ky = ? FOR UPDATE
                """, logId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy bản ghi nhật ký.");
                dossierId = r.getLong(1);
                scheduleId = r.getLong(2);
                date = r.getDate(3).toLocalDate();
                oldStatus = r.getString(4);
                schStart = r.getDate(5).toLocalDate();
                schEnd = r.getDate(6).toLocalDate();
                schTask = r.getString(7);
            }
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(parent.workflow(), c, dossierId);
            if (ctx.studentAccountId() != actorAccountId) {
                throw new BusinessException("Sinh viên khác không được chỉnh sửa nhật ký này.");
            }
            if (!"CHO_XAC_NHAN".equals(oldStatus)) {
                throw new BusinessException("Nhật ký đã được xác nhận, không thể tự chỉnh sửa.");
            }
            validateLogRange(schStart, schEnd, new LogDraft(scheduleId, date, draft.content(), draft.result(),
                    draft.checkIn(), draft.checkOut(), draft.evidence()));
            try (var p = c.prepareStatement("""
                UPDATE nhat_ky_va_chuyen_can
                SET noi_dung=?, ket_qua=?, gio_vao=?, gio_ra=?, minh_chung=?
                WHERE id_nhat_ky=?
                """)) {
                p.setString(1, draft.content());
                p.setString(2, draft.result());
                if (draft.checkIn() == null) p.setNull(3, Types.TIMESTAMP); else p.setTimestamp(3, Timestamp.valueOf(draft.checkIn()));
                if (draft.checkOut() == null) p.setNull(4, Types.TIMESTAMP); else p.setTimestamp(4, Timestamp.valueOf(draft.checkOut()));
                p.setString(5, draft.evidence());
                p.setLong(6, logId);
                p.executeUpdate();
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "CAP_NHAT_NHAT_KY",
                    oldStatus, oldStatus, "Ngày " + date);
            return new LogItem(logId, dossierId, scheduleId, schTask, date, draft.content(), draft.result(),
                    oldStatus, draft.checkIn(), draft.checkOut(), draft.evidence(), "", null, "", null);
        });
    }

    LogItem confirmLog(long actorAccountId, long logId, String attendanceStatus, String comment)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_CONFIRM_ATTENDANCE.contains(attendanceStatus)) {
            throw new BusinessException("Trạng thái chuyên cần xác nhận phải là CO_MAT, VANG_CO_PHEP hoặc VANG_KHONG_PHEP.");
        }
        return parent.inTx(c -> {
            long dossierId;
            String oldStatus;
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT dc.id_ho_so, n.trang_thai_chuyen_can
                FROM nhat_ky_va_chuyen_can n
                JOIN lich_bieu_thuc_tap l ON l.id_lich = n.id_lich
                JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
                WHERE n.id_nhat_ky = ? FOR UPDATE
                """, logId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy bản ghi nhật ký.");
                dossierId = r.getLong(1);
                oldStatus = r.getString(2);
            }
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(parent.workflow(), c, dossierId);
            if (!parent.isAssignedSupervisor(c, actorAccountId, ctx)) {
                throw new BusinessException("Chỉ người được phân công phụ trách hồ sơ mới được xác nhận nhật ký.");
            }
            try (var p = MysqlTrackingDao.stmt(c, """
                UPDATE nhat_ky_va_chuyen_can
                SET id_nguoi_xac_nhan=?, trang_thai_chuyen_can=?, nhan_xet=?, thoi_gian_xac_nhan=CURRENT_TIMESTAMP
                WHERE id_nhat_ky=?
                """, actorAccountId, attendanceStatus, comment == null ? "" : comment, logId)) {
                p.executeUpdate();
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "XAC_NHAN_NHAT_KY",
                    oldStatus, attendanceStatus, comment == null ? "" : comment);
            return fetchLogs(c, dossierId).stream().filter(l -> l.id() == logId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được nhật ký sau khi xác nhận."));
        });
    }

    List<ScheduleItem> fetchSchedules(Connection c, long dossierId, LocalDate today) throws SQLException {
        return parent.query(c, """
            SELECT l.id_lich, dc.id_ho_so, l.id_de_cuong, l.tu_ngay, l.den_ngay,
                   l.nhiem_vu, l.san_pham_du_kien, l.trang_thai
            FROM lich_bieu_thuc_tap l
            JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
            WHERE dc.id_ho_so = ?
            ORDER BY l.tu_ngay ASC, l.id_lich ASC
            """, r -> {
                LocalDate end = r.getDate(5).toLocalDate();
                String status = r.getString(8);
                return new ScheduleItem(r.getLong(1), r.getLong(2), r.getLong(3), r.getDate(4).toLocalDate(),
                        end, r.getString(6), r.getString(7), status,
                        TrackingCalculations.isOverdue(end, status, today));
            }, dossierId);
    }

    List<LogItem> fetchLogs(Connection c, long dossierId) throws SQLException {
        return parent.query(c, """
            SELECT n.id_nhat_ky, dc.id_ho_so, n.id_lich, l.nhiem_vu, n.ngay, n.noi_dung, n.ket_qua,
                   n.trang_thai_chuyen_can, n.gio_vao, n.gio_ra, n.minh_chung, n.nhan_xet,
                   n.id_nguoi_xac_nhan, COALESCE(t.ho_ten, ''), n.thoi_gian_xac_nhan
            FROM nhat_ky_va_chuyen_can n
            JOIN lich_bieu_thuc_tap l ON l.id_lich = n.id_lich
            JOIN de_cuong_thuc_tap dc ON dc.id_de_cuong = l.id_de_cuong
            LEFT JOIN tai_khoan t ON t.id_tai_khoan = n.id_nguoi_xac_nhan
            WHERE dc.id_ho_so = ?
            ORDER BY n.ngay DESC, n.id_nhat_ky DESC
            """, r -> new LogItem(
                r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4), r.getDate(5).toLocalDate(),
                r.getString(6), r.getString(7), r.getString(8),
                MysqlTrackingDao.toLocalDateTime(r.getTimestamp(9)), MysqlTrackingDao.toLocalDateTime(r.getTimestamp(10)),
                r.getString(11), r.getString(12), MysqlTrackingDao.nullableLong(r, 13), r.getString(14),
                MysqlTrackingDao.toLocalDateTime(r.getTimestamp(15))), dossierId);
    }

    long requireConfirmedOutline(Connection c, long dossierId) throws SQLException, BusinessException {
        try (var p = MysqlTrackingDao.stmt(c, "SELECT id_de_cuong, trang_thai FROM de_cuong_thuc_tap WHERE id_ho_so = ? FOR UPDATE",
                dossierId); var r = p.executeQuery()) {
            if (!r.next() || !"DA_XAC_NHAN".equals(r.getString(2))) {
                throw new BusinessException("Hồ sơ chưa có đề cương được xác nhận để lập lịch biểu.");
            }
            return r.getLong(1);
        }
    }

    private void validateScheduleDates(DossierContext ctx, LocalDate start, LocalDate end) throws BusinessException {
        if (end.isBefore(start)) throw new BusinessException("Ngày kết thúc không được trước ngày bắt đầu.");
        LocalDate minDate = ctx.actualStart() != null ? ctx.actualStart() : ctx.roundStart();
        LocalDate maxDate = ctx.actualEnd() != null ? ctx.actualEnd() : ctx.roundEnd();
        if ((minDate != null && start.isBefore(minDate)) || (maxDate != null && end.isAfter(maxDate))) {
            throw new BusinessException("Mốc lịch biểu phải nằm trong thời gian thực tập (" + minDate + " đến " + maxDate + ").");
        }
    }

    private void validateLogRange(LocalDate start, LocalDate end, LogDraft draft) throws BusinessException {
        if (draft.date().isBefore(start) || draft.date().isAfter(end)) {
            throw new BusinessException("Ngày nhật ký phải nằm trong khoảng thời gian của mục lịch (" + start + " đến " + end + ").");
        }
        if (draft.checkIn() != null && draft.checkOut() != null && draft.checkOut().isBefore(draft.checkIn())) {
            throw new BusinessException("Giờ ra không được trước giờ vào.");
        }
    }
}
