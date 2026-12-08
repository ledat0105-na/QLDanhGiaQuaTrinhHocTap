package vn.quanlythuctap.server.theodoi;

import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.theodoi.MysqlTrackingDao.DossierContext;
import vn.quanlythuctap.server.theodoi.TrackingStore.HistoryItem;
import vn.quanlythuctap.server.theodoi.TrackingStore.IncidentDraft;
import vn.quanlythuctap.server.theodoi.TrackingStore.IncidentItem;
import vn.quanlythuctap.server.theodoi.TrackingStore.IncidentUpdate;

/** Bounded context DAO for tracking incidents and dossier audit history (extracted from MysqlTrackingDao). */
final class MysqlTrackingIncidentDao {
    private final MysqlTrackingDao parent;

    MysqlTrackingIncidentDao(MysqlTrackingDao parent) {
        this.parent = parent;
    }

    List<IncidentItem> listIncidents(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        try (var c = parent.open()) {
            DossierContext ctx = parent.loadDossier(c, dossierId, false);
            parent.requireCanView(c, actorAccountId, ctx);
            return parent.fetchIncidents(c, dossierId);
        }
    }

    IncidentItem createIncident(long actorAccountId, long dossierId, IncidentDraft draft)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_INCIDENT_TYPE.contains(draft.eventType())) {
            throw new BusinessException("Loại sự kiện phải là GIAM_SAT hoặc SU_CO.");
        }
        return parent.inTx(c -> {
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanView(c, actorAccountId, ctx);
            if (draft.assigneeAccountId() != null) parent.requireStaffAccount(c, draft.assigneeAccountId());
            String status = draft.assigneeAccountId() != null ? "DANG_XU_LY" : "MO";
            long id;
            try (var p = c.prepareStatement("""
                INSERT INTO su_co_va_giam_sat
                  (id_ho_so, id_nguoi_bao, id_nguoi_xu_ly, loai_su_kien, noi_dung, huong_xu_ly, trang_thai, ngay_ghi_nhan)
                VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, Statement.RETURN_GENERATED_KEYS)) {
                p.setLong(1, dossierId);
                p.setLong(2, actorAccountId);
                if (draft.assigneeAccountId() == null) p.setNull(3, Types.BIGINT); else p.setLong(3, draft.assigneeAccountId());
                p.setString(4, draft.eventType());
                p.setString(5, draft.content());
                p.setString(6, draft.resolution() == null ? "" : draft.resolution());
                p.setString(7, status);
                p.executeUpdate();
                try (var keys = p.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã sự cố.");
                    id = keys.getLong(1);
                }
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "GIAM_SAT_SU_CO", "GHI_NHAN_" + draft.eventType(),
                    "", status, draft.content());
            return parent.fetchIncidents(c, dossierId).stream().filter(i -> i.id() == id).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được sự cố vừa tạo."));
        });
    }

    IncidentItem updateIncident(long actorAccountId, long incidentId, IncidentUpdate update)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_INCIDENT_STATUS.contains(update.status())) {
            throw new BusinessException("Trạng thái sự cố phải là MO, DANG_XU_LY hoặc DA_XU_LY.");
        }
        return parent.inTx(c -> {
            if (parent.hasRole(c, actorAccountId, "SINH_VIEN") && !parent.hasAnyStaffRole(c, actorAccountId)) {
                throw new BusinessException("Sinh viên không có quyền cập nhật trạng thái xử lý sự cố.");
            }
            long dossierId;
            Long oldAssignee;
            String oldResolution, oldStatus;
            try (var p = MysqlTrackingDao.stmt(c, """
                SELECT id_ho_so, id_nguoi_xu_ly, huong_xu_ly, trang_thai
                FROM su_co_va_giam_sat WHERE id_su_co = ? FOR UPDATE
                """, incidentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy phản ánh hoặc sự cố.");
                dossierId = r.getLong(1);
                oldAssignee = MysqlTrackingDao.nullableLong(r, 2);
                oldResolution = r.getString(3);
                oldStatus = r.getString(4);
            }
            DossierContext ctx = parent.loadDossier(c, dossierId, true);
            parent.requireCanView(c, actorAccountId, ctx);
            String resolution = update.resolution() == null ? oldResolution : update.resolution();
            if ("DA_XU_LY".equals(update.status()) && resolution.isBlank()) {
                throw new BusinessException("Không thể đóng sự cố khi chưa ghi hướng xử lý.");
            }
            Long assigneeId = update.assigneeAccountId() != null ? update.assigneeAccountId() : oldAssignee;
            if (assigneeId != null) parent.requireStaffAccount(c, assigneeId);
            try (var p = c.prepareStatement("""
                UPDATE su_co_va_giam_sat SET id_nguoi_xu_ly=?, huong_xu_ly=?, trang_thai=? WHERE id_su_co=?
                """)) {
                if (assigneeId == null) p.setNull(1, Types.BIGINT); else p.setLong(1, assigneeId);
                p.setString(2, resolution);
                p.setString(3, update.status());
                p.setLong(4, incidentId);
                p.executeUpdate();
            }
            MysqlTrackingDao.writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "GIAM_SAT_SU_CO", "CAP_NHAT_SU_CO",
                    oldStatus, update.status(), resolution);
            return parent.fetchIncidents(c, dossierId).stream().filter(i -> i.id() == incidentId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được sự cố sau cập nhật."));
        });
    }

    List<HistoryItem> listDossierHistory(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = parent.open()) {
            DossierContext ctx = parent.loadDossier(c, dossierId, false);
            parent.requireCanView(c, actorAccountId, ctx);
            return parent.query(c, """
                SELECT l.id_lich_su, l.id_ho_so, l.id_dot, l.id_nguoi_xu_ly, t.ho_ten,
                       l.buoc_xu_ly, l.hanh_dong, l.trang_thai_cu, l.trang_thai_moi, l.ly_do, l.thoi_gian
                FROM lich_su_xu_ly l
                JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_xu_ly
                WHERE l.id_ho_so = ?
                ORDER BY l.thoi_gian DESC, l.id_lich_su DESC LIMIT 200
                """, r -> new HistoryItem(
                    r.getLong(1), MysqlTrackingDao.nullableLong(r, 2), MysqlTrackingDao.nullableLong(r, 3),
                    r.getLong(4), r.getString(5), r.getString(6), r.getString(7), r.getString(8),
                    r.getString(9), r.getString(10), r.getTimestamp(11).toLocalDateTime()), dossierId);
        }
    }
}
