package vn.quanlythuctap.server.theodoi;

import java.math.BigDecimal;
import vn.quanlythuctap.server.model.WorkflowIntegrity;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.*;

/** Kho dữ liệu MySQL độc lập cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03 - chỉ dùng SELECT/INSERT/UPDATE). */
final class MysqlTrackingDao implements TrackingStore {
    private static final String ACTIVE_ROLE = """
        AND v.hieu_luc_tu <= CURRENT_DATE
        AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den >= CURRENT_DATE)
        """;
    private static final String ACTIVE_ASSIGNMENT = """
        AND p.trang_thai='HIEU_LUC'
        AND p.ngay_bat_dau <= CURRENT_DATE
        AND (p.ngay_ket_thuc IS NULL OR p.ngay_ket_thuc >= CURRENT_DATE)
        """;

    private record DossierContext(
            long dossierId, long roundId, long departmentId, long studentAccountId,
            Long organisationId, Long advisorAccountId, String status,
            LocalDate actualStart, LocalDate actualEnd, LocalDate roundStart, LocalDate roundEnd) {}

    @FunctionalInterface private interface Mapper<T> { T map(ResultSet r) throws SQLException; }
    @FunctionalInterface private interface TxWork<T> { T apply(Connection c) throws SQLException, BusinessException; }

    private final String url;
    private final String user;
    private final String password;
    private final WorkflowStore workflow;
    private final WorkflowPipeline pipeline;

    MysqlTrackingDao(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.workflow=new MysqlStore(url,user,password);this.pipeline=workflow.pipeline();
    }

    private Connection open() throws SQLException {
        return vn.quanlythuctap.server.monitoring.DbMonitor.connect(url, user, password, "TrackingDao");
    }

    private static PreparedStatement stmt(Connection c, String sql, Object... args) throws SQLException {
        var p = c.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
            return p;
        } catch (SQLException e) {
            p.close();
            throw e;
        }
    }

    private <T> List<T> query(Connection c, String sql, Mapper<T> mapper, Object... args) throws SQLException {
        List<T> rows = new ArrayList<>();
        try (var p = stmt(c, sql, args); var r = p.executeQuery()) {
            while (r.next()) rows.add(mapper.map(r));
        }
        return rows;
    }

    private <T> T inTx(TxWork<T> work) throws SQLException, BusinessException {
        try (var c = open()) {
            c.setAutoCommit(false);
            try {
                T result = work.apply(c);
                c.commit();
                return result;
            } catch (SQLException | BusinessException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rb) { e.addSuppressed(rb); }
                throw e;
            }
        }
    }

    @Override
    public ProgressReport getProgressReport(long actorAccountId, Long roundId) throws SQLException, BusinessException {
        try (var c = open()) {
            requireActiveAccount(c, actorAccountId);
            String sql = """
                SELECT h.id_ho_so, d.id_dot, d.ten_dot, s.id_sinh_vien, s.id_tai_khoan,
                       s.ma_sinh_vien, t.ho_ten, h.id_don_vi_tt, COALESCE(dv.ten_don_vi, 'Chưa có đơn vị'),
                       h.vi_tri_cong_viec, h.trang_thai, h.ngay_bat_dau_thuc_te, h.ngay_ket_thuc_thuc_te,
                       d.ngay_bat_dau, d.ngay_ket_thuc, dc.id_de_cuong, COALESCE(dc.trang_thai, 'CHUA_CO'),
                       kq.trang_thai, kq.diem_tong_ket, COALESCE(kq.ket_luan, '')
                FROM ho_so_thuc_tap h
                JOIN xet_dieu_kien x ON x.id_xet = h.id_xet
                JOIN sinh_vien s ON s.id_sinh_vien = x.id_sinh_vien
                JOIN tai_khoan t ON t.id_tai_khoan = s.id_tai_khoan
                JOIN ke_hoach_va_dot_thuc_tap d ON d.id_dot = x.id_dot
                LEFT JOIN don_vi_thuc_tap dv ON dv.id_don_vi_tt = h.id_don_vi_tt
                LEFT JOIN de_cuong_thuc_tap dc ON dc.id_ho_so = h.id_ho_so
                LEFT JOIN ket_qua_thuc_tap kq ON kq.id_ho_so = h.id_ho_so
                WHERE (
                    s.id_tai_khoan = ?
                    OR h.id_gvhd = ?
                    OR EXISTS (SELECT 1 FROM nguoi_phu_trach_ho_so p WHERE p.id_ho_so = h.id_ho_so AND p.id_tai_khoan = ?
                """ + ACTIVE_ASSIGNMENT + """
                    )
                    OR EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan = ?
                               AND v.ma_vai_tro IN ('DON_VI_THUC_TAP','NGUOI_TIEP_NHAN') AND v.id_don_vi_tt = h.id_don_vi_tt
                """ + ACTIVE_ROLE + """
                    )
                    OR EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan = ?
                               AND v.ma_vai_tro IN ('TRUONG_KHOA','PHO_KHOA','GIAO_VU') AND v.id_don_vi = d.id_khoa
                """ + ACTIVE_ROLE + """
                    )
                    OR EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan = ?
                               AND v.ma_vai_tro IN ('NHAN_VIEN_DAO_TAO','PHO_PHONG_DAO_TAO','NHAN_VIEN_CTSV','PHO_PHONG_CTSV','BAN_GIAM_HIEU','QUAN_TRI')
                """ + ACTIVE_ROLE + """
                    )
                )
                """ + (roundId != null && roundId > 0 ? " AND d.id_dot = ?" : "") + " ORDER BY h.id_ho_so DESC LIMIT 500";

            List<Object> params = new ArrayList<>(List.of(actorAccountId, actorAccountId, actorAccountId,
                    actorAccountId, actorAccountId, actorAccountId));
            if (roundId != null && roundId > 0) params.add(roundId);

            record BaseRow(long dossierId, long roundId, String roundName, long studentId, long studentAccountId,
                           String studentCode, String studentName, Long orgId, String orgName, String position,
                           String dossierStatus, LocalDate actualStart, LocalDate actualEnd, LocalDate roundStart,
                           LocalDate roundEnd, Long outlineId, String outlineStatus,
                           String resultStatus, BigDecimal finalScore, String conclusion) {}

            List<BaseRow> baseRows = query(c, sql, r -> new BaseRow(
                    r.getLong(1), r.getLong(2), r.getString(3), r.getLong(4), r.getLong(5),
                    r.getString(6), r.getString(7), nullableLong(r, 8), r.getString(9), r.getString(10),
                    r.getString(11), toLocalDate(r.getDate(12)), toLocalDate(r.getDate(13)),
                    toLocalDate(r.getDate(14)), toLocalDate(r.getDate(15)), nullableLong(r, 16), r.getString(17),
                    r.getString(18) == null ? "" : r.getString(18), r.getBigDecimal(19), r.getString(20)
            ), params.toArray());

            LocalDate today = LocalDate.now();
            List<TrackingDossier> items = new ArrayList<>();
            int inProgress = 0, completed = 0, overdueDossiers = 0, openIncidentDossiers = 0,
                    readyForResult = 0, recordedResult = 0;

            for (BaseRow row : baseRows) {
                List<ScheduleItem> sch = fetchSchedules(c, row.dossierId(), today);
                int totalSch = sch.size();
                int compSch = (int) sch.stream().filter(s -> "HOAN_THANH".equals(s.status())).count();
                int overdueSch = (int) sch.stream().filter(ScheduleItem::overdue).count();

                List<LogItem> logItems = fetchLogs(c, row.dossierId());
                AttendanceSummary att = TrackingCalculations.summarizeAttendance(logItems);

                List<IncidentItem> incItems = fetchIncidents(c, row.dossierId());
                int openInc = (int) incItems.stream().filter(i -> "MO".equals(i.status())).count();
                int inProgInc = (int) incItems.stream().filter(i -> "DANG_XU_LY".equals(i.status())).count();
                int resInc = (int) incItems.stream().filter(i -> "DA_XU_LY".equals(i.status())).count();

                boolean hasComment = hasSubmittedSheet(c, row.dossierId(), "NHAN_XET");
                boolean hasScore = hasSubmittedSheet(c, row.dossierId(), "CHAM_DIEM");

                List<String> alerts = TrackingCalculations.buildAlerts(
                        row.dossierStatus(), totalSch, overdueSch, att.totalEntries(), att.pendingDays(),
                        att.unexcusedDays(), openInc, inProgInc, hasComment, hasScore, row.resultStatus());

                items.add(new TrackingDossier(
                        row.dossierId(), row.roundId(), row.roundName(), row.studentId(), row.studentAccountId(),
                        row.studentCode(), row.studentName(), row.orgId(), row.orgName(), row.position(),
                        row.dossierStatus(), row.actualStart(), row.actualEnd(), row.roundStart(), row.roundEnd(),
                        row.outlineId(), row.outlineStatus(), totalSch, compSch, overdueSch,
                        att.totalEntries(), att.presentDays(), att.pendingDays(),
                        openInc, inProgInc, resInc, hasComment, hasScore,
                        row.resultStatus(), row.finalScore(), row.conclusion(), alerts));

                if ("DANG_THUC_TAP".equals(row.dossierStatus())) inProgress++;
                if ("HOAN_THANH".equals(row.dossierStatus())) completed++;
                if (overdueSch > 0) overdueDossiers++;
                if (openInc + inProgInc > 0) openIncidentDossiers++;
                if (hasComment && hasScore && row.resultStatus().isBlank()) readyForResult++;
                if ("DA_GHI_NHAN".equals(row.resultStatus())) recordedResult++;
            }
            return new ProgressReport(items.size(), inProgress, completed, overdueDossiers,
                    openIncidentDossiers, readyForResult, recordedResult, List.copyOf(items));
        }
    }

    @Override
    public List<AssigneeOption> listTrackingAssignees(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            return query(c, """
                SELECT DISTINCT t.id_tai_khoan, t.ho_ten, t.ma_vai_tro
                FROM tai_khoan t
                WHERE t.trang_thai = 'HOAT_DONG' AND t.ma_vai_tro <> 'SINH_VIEN'
                ORDER BY t.ho_ten LIMIT 200
                """, r -> new AssigneeOption(r.getLong(1), r.getString(2), r.getString(3)));
        }
    }

    @Override
    public List<ScheduleItem> listSchedules(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            return fetchSchedules(c, dossierId, LocalDate.now());
        }
    }

    @Override
    public ScheduleItem createSchedule(long actorAccountId, long dossierId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanManageSchedule(c, actorAccountId, ctx);
            WorkflowIntegrity.editable(workflow,c,ctx.dossierId());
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
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "LICH_BIEU", "TAO_LICH_BIEU", "", status, draft.task());
            return new ScheduleItem(id, dossierId, outlineId, draft.startDate(), draft.endDate(),
                    draft.task(), draft.expectedDeliverable(), status,
                    TrackingCalculations.isOverdue(draft.endDate(), status, LocalDate.now()));
        });
    }

    @Override
    public ScheduleItem updateSchedule(long actorAccountId, long scheduleId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return inTx(c -> {
            long dossierId, outlineId;
            String oldStatus;
            try (var p = stmt(c, """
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
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanManageSchedule(c, actorAccountId, ctx);
            validateScheduleDates(ctx, draft.startDate(), draft.endDate());
            String status = draft.status() == null || draft.status().isBlank() ? oldStatus : draft.status();
            if (!TrackingCalculations.VALID_SCHEDULE_STATUS.contains(status)) {
                throw new BusinessException("Trạng thái mốc lịch không hợp lệ.");
            }
            try (var p = stmt(c, """
                UPDATE lich_bieu_thuc_tap
                SET tu_ngay=?, den_ngay=?, nhiem_vu=?, san_pham_du_kien=?, trang_thai=?
                WHERE id_lich=?
                """, Date.valueOf(draft.startDate()), Date.valueOf(draft.endDate()),
                    draft.task(), draft.expectedDeliverable(), status, scheduleId)) {
                p.executeUpdate();
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "LICH_BIEU", "CAP_NHAT_LICH_BIEU",
                    oldStatus, status, draft.task());
            return new ScheduleItem(scheduleId, dossierId, outlineId, draft.startDate(), draft.endDate(),
                    draft.task(), draft.expectedDeliverable(), status,
                    TrackingCalculations.isOverdue(draft.endDate(), status, LocalDate.now()));
        });
    }

    @Override
    public DossierLogsView listLogsAndAttendance(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            List<LogItem> logs = fetchLogs(c, dossierId);
            return new DossierLogsView(logs, TrackingCalculations.summarizeAttendance(logs));
        }
    }

    @Override
    public LogItem createLog(long actorAccountId, long dossierId, LogDraft draft)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(workflow,c,dossierId);
            if (ctx.studentAccountId() != actorAccountId) {
                throw new BusinessException("Chỉ sinh viên sở hữu hồ sơ mới được ghi nhật ký thực tập.");
            }
            LocalDate schStart, schEnd;
            String schTask;
            try (var p = stmt(c, """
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
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "GHI_NHAT_KY",
                    "", "CHO_XAC_NHAN", "Ngày " + draft.date());
            return new LogItem(id, dossierId, draft.scheduleId(), schTask, draft.date(), draft.content(),
                    draft.result(), "CHO_XAC_NHAN", draft.checkIn(), draft.checkOut(),
                    draft.evidence(), "", null, "", null);
        });
    }

    @Override
    public LogItem updateLog(long actorAccountId, long logId, LogDraft draft) throws SQLException, BusinessException {
        return inTx(c -> {
            long dossierId, scheduleId;
            LocalDate date, schStart, schEnd;
            String oldStatus, schTask;
            try (var p = stmt(c, """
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
            DossierContext ctx = loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(workflow,c,dossierId);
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
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "CAP_NHAT_NHAT_KY",
                    oldStatus, oldStatus, "Ngày " + date);
            return new LogItem(logId, dossierId, scheduleId, schTask, date, draft.content(), draft.result(),
                    oldStatus, draft.checkIn(), draft.checkOut(), draft.evidence(), "", null, "", null);
        });
    }

    @Override
    public LogItem confirmLog(long actorAccountId, long logId, String attendanceStatus, String comment)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_CONFIRM_ATTENDANCE.contains(attendanceStatus)) {
            throw new BusinessException("Trạng thái chuyên cần xác nhận phải là CO_MAT, VANG_CO_PHEP hoặc VANG_KHONG_PHEP.");
        }
        return inTx(c -> {
            long dossierId;
            String oldStatus;
            try (var p = stmt(c, """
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
            DossierContext ctx = loadDossier(c, dossierId, true);
            WorkflowIntegrity.editable(workflow,c,dossierId);
            if (!isAssignedSupervisor(c, actorAccountId, ctx)) {
                throw new BusinessException("Chỉ người được phân công phụ trách hồ sơ mới được xác nhận nhật ký.");
            }
            try (var p = stmt(c, """
                UPDATE nhat_ky_va_chuyen_can
                SET id_nguoi_xac_nhan=?, trang_thai_chuyen_can=?, nhan_xet=?, thoi_gian_xac_nhan=CURRENT_TIMESTAMP
                WHERE id_nhat_ky=?
                """, actorAccountId, attendanceStatus, comment == null ? "" : comment, logId)) {
                p.executeUpdate();
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "NHAT_KY", "XAC_NHAN_NHAT_KY",
                    oldStatus, attendanceStatus, comment == null ? "" : comment);
            return fetchLogs(c, dossierId).stream().filter(l -> l.id() == logId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được nhật ký sau khi xác nhận."));
        });
    }

    @Override
    public List<IncidentItem> listIncidents(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            return fetchIncidents(c, dossierId);
        }
    }

    @Override
    public IncidentItem createIncident(long actorAccountId, long dossierId, IncidentDraft draft)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_INCIDENT_TYPE.contains(draft.eventType())) {
            throw new BusinessException("Loại sự kiện phải là GIAM_SAT hoặc SU_CO.");
        }
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanView(c, actorAccountId, ctx);
            if (draft.assigneeAccountId() != null) requireStaffAccount(c, draft.assigneeAccountId());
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
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "GIAM_SAT_SU_CO", "GHI_NHAN_" + draft.eventType(),
                    "", status, draft.content());
            return fetchIncidents(c, dossierId).stream().filter(i -> i.id() == id).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được sự cố vừa tạo."));
        });
    }

    @Override
    public IncidentItem updateIncident(long actorAccountId, long incidentId, IncidentUpdate update)
            throws SQLException, BusinessException {
        if (!TrackingCalculations.VALID_INCIDENT_STATUS.contains(update.status())) {
            throw new BusinessException("Trạng thái sự cố phải là MO, DANG_XU_LY hoặc DA_XU_LY.");
        }
        return inTx(c -> {
            if (hasRole(c, actorAccountId, "SINH_VIEN") && !hasAnyStaffRole(c, actorAccountId)) {
                throw new BusinessException("Sinh viên không có quyền cập nhật trạng thái xử lý sự cố.");
            }
            long dossierId;
            Long oldAssignee;
            String oldResolution, oldStatus;
            try (var p = stmt(c, """
                SELECT id_ho_so, id_nguoi_xu_ly, huong_xu_ly, trang_thai
                FROM su_co_va_giam_sat WHERE id_su_co = ? FOR UPDATE
                """, incidentId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy phản ánh hoặc sự cố.");
                dossierId = r.getLong(1);
                oldAssignee = nullableLong(r, 2);
                oldResolution = r.getString(3);
                oldStatus = r.getString(4);
            }
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanView(c, actorAccountId, ctx);
            String resolution = update.resolution() == null ? oldResolution : update.resolution();
            if ("DA_XU_LY".equals(update.status()) && resolution.isBlank()) {
                throw new BusinessException("Không thể đóng sự cố khi chưa ghi hướng xử lý.");
            }
            Long assigneeId = update.assigneeAccountId() != null ? update.assigneeAccountId() : oldAssignee;
            if (assigneeId != null) requireStaffAccount(c, assigneeId);
            try (var p = c.prepareStatement("""
                UPDATE su_co_va_giam_sat SET id_nguoi_xu_ly=?, huong_xu_ly=?, trang_thai=? WHERE id_su_co=?
                """)) {
                if (assigneeId == null) p.setNull(1, Types.BIGINT); else p.setLong(1, assigneeId);
                p.setString(2, resolution);
                p.setString(3, update.status());
                p.setLong(4, incidentId);
                p.executeUpdate();
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "GIAM_SAT_SU_CO", "CAP_NHAT_SU_CO",
                    oldStatus, update.status(), resolution);
            return fetchIncidents(c, dossierId).stream().filter(i -> i.id() == incidentId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được sự cố sau cập nhật."));
        });
    }

    @Override
    public List<HistoryItem> listDossierHistory(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            return query(c, """
                SELECT l.id_lich_su, l.id_ho_so, l.id_dot, l.id_nguoi_xu_ly, t.ho_ten,
                       l.buoc_xu_ly, l.hanh_dong, l.trang_thai_cu, l.trang_thai_moi, l.ly_do, l.thoi_gian
                FROM lich_su_xu_ly l
                JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_xu_ly
                WHERE l.id_ho_so = ?
                ORDER BY l.thoi_gian DESC, l.id_lich_su DESC LIMIT 200
                """, r -> new HistoryItem(
                    r.getLong(1), nullableLong(r, 2), nullableLong(r, 3), r.getLong(4), r.getString(5),
                    r.getString(6), r.getString(7), r.getString(8), r.getString(9),
                    r.getString(10), r.getTimestamp(11).toLocalDateTime()), dossierId);
        }
    }

    @Override
    public List<RubricCriterion> listRubricCriteria(long actorAccountId, long roundId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            requireActiveAccount(c, actorAccountId);
            return fetchCriteria(c, roundId);
        }
    }

    @Override
    public List<RubricCriterion> saveRubricCriteria(long actorAccountId, long roundId, List<RubricCriterionDraft> criteria)
            throws SQLException, BusinessException {
        return inTx(c -> {
            long departmentId;
            try (var p = stmt(c, "SELECT id_khoa FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=? FOR UPDATE", roundId);
                 var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy đợt thực tập.");
                departmentId = r.getLong(1);
            }
            requireFacultyOrAcademicRole(c, actorAccountId, departmentId);
            try (var p = stmt(c, """
                SELECT 1 FROM diem_theo_tieu_chi dt
                JOIN tieu_chi_cham_diem tc ON tc.id_tieu_chi = dt.id_tieu_chi
                WHERE tc.id_dot = ? LIMIT 1
                """, roundId); var r = p.executeQuery()) {
                if (r.next()) {
                    throw new BusinessException("Bộ tiêu chí của đợt đã được dùng chấm điểm, không thể ghi đè.");
                }
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (RubricCriterionDraft item : criteria) {
                sum = sum.add(item.weight().setScale(2, RoundingMode.HALF_UP));
            }
            if (sum.compareTo(TrackingCalculations.HUNDRED) != 0) {
                throw new BusinessException("Tổng trọng số các tiêu chí phải bằng đúng 100% (hiện tại: " + sum + "%).");
            }
            List<RubricCriterion> existing = fetchCriteria(c, roundId);
            if (criteria.size() < existing.size()) {
                throw new BusinessException("Không thể giảm số tiêu chí đã tạo; hãy điều chỉnh trọng số hoặc giữ đúng số lượng tiêu chí.");
            }
            for (int i = 0; i < criteria.size(); i++) {
                RubricCriterionDraft item = criteria.get(i);
                BigDecimal maxScore = item.maxScore().setScale(2, RoundingMode.HALF_UP);
                BigDecimal weight = item.weight().setScale(2, RoundingMode.HALF_UP);
                int order = item.order() > 0 ? item.order() : (i + 1);
                if (i < existing.size()) {
                    try (var p = stmt(c, """
                        UPDATE tieu_chi_cham_diem SET ten_tieu_chi=?, diem_toi_da=?, trong_so=?, thu_tu=?
                        WHERE id_tieu_chi=?
                        """, item.name(), maxScore, weight, order, existing.get(i).id())) {
                        p.executeUpdate();
                    }
                } else {
                    try (var p = stmt(c, """
                        INSERT INTO tieu_chi_cham_diem (id_dot, ten_tieu_chi, diem_toi_da, trong_so, thu_tu)
                        VALUES (?, ?, ?, ?, ?)
                        """, roundId, item.name(), maxScore, weight, order)) {
                        p.executeUpdate();
                    }
                }
            }
            writeHistory(c, null, roundId, actorAccountId, "DANH_GIA", "CAU_HINH_TIEU_CHI",
                    "", "HIEU_LUC", "Cấu hình " + criteria.size() + " tiêu chí");
            return fetchCriteria(c, roundId);
        });
    }

    @Override
    public EvaluationBundle getEvaluationBundle(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            DossierContext ctx = loadDossier(c, dossierId, false);
            requireCanView(c, actorAccountId, ctx);
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            List<EvaluationSheet> all = fetchEvaluations(c, dossierId);
            List<EvaluationSheet> commentSheets = all.stream().filter(s -> "NHAN_XET".equals(s.sheetType())).toList();
            List<EvaluationSheet> scoreSheets = all.stream().filter(s -> "CHAM_DIEM".equals(s.sheetType())).toList();
            InternshipResult result = fetchResult(c, dossierId);
            return new EvaluationBundle(dossierId, ctx.roundId(), criteria, TrackingCalculations.totalWeight(criteria),
                    commentSheets, scoreSheets, result);
        }
    }

    @Override
    public EvaluationSheet saveCommentSheet(long actorAccountId, long dossierId, String generalComment, boolean submit)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanEvaluate(c, actorAccountId, ctx);
            ensureResultEditable(c, dossierId);
            String status = submit ? "DA_NOP" : "NHAP";
            Long existingId = findEditableSheetId(c, dossierId, actorAccountId, "NHAN_XET");
            long sheetId;
            if (existingId != null) {
                sheetId = existingId;
                try (var p = stmt(c, """
                    UPDATE phieu_danh_gia SET nhan_xet_chung=?, ngay_nop=CURRENT_TIMESTAMP, trang_thai=?
                    WHERE id_phieu=?
                    """, generalComment, status, sheetId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = c.prepareStatement("""
                    INSERT INTO phieu_danh_gia (id_ho_so, id_nguoi_danh_gia, loai_phieu, nhan_xet_chung, ngay_nop, trang_thai)
                    VALUES (?, ?, 'NHAN_XET', ?, CURRENT_TIMESTAMP, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, dossierId);
                    p.setLong(2, actorAccountId);
                    p.setString(3, generalComment);
                    p.setString(4, status);
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không đọc được mã phiếu nhận xét.");
                        sheetId = keys.getLong(1);
                    }
                }
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_NHAN_XET",
                    "", status, generalComment);
            return fetchEvaluations(c, dossierId).stream().filter(s -> s.id() == sheetId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được phiếu nhận xét."));
        });
    }

    @Override
    public EvaluationSheet saveScoreSheet(long actorAccountId, long dossierId, String generalComment,
                                          boolean submit, List<ScoreLineDraft> scores)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanEvaluate(c, actorAccountId, ctx);
            ensureResultEditable(c, dossierId);
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            if (criteria.isEmpty()) {
                throw new BusinessException("Đợt thực tập chưa cấu hình bộ tiêu chí chấm điểm.");
            }
            Map<Long, RubricCriterion> byId = new LinkedHashMap<>();
            for (RubricCriterion tc : criteria) byId.put(tc.id(), tc);

            Set<Long> seen = new HashSet<>();
            for (ScoreLineDraft line : scores) {
                RubricCriterion tc = byId.get(line.criterionId());
                if (tc == null) throw new BusinessException("Tiêu chí chấm điểm không thuộc đợt thực tập của hồ sơ.");
                if (!seen.add(line.criterionId())) throw new BusinessException("Trùng tiêu chí chấm điểm trong cùng phiếu.");
                if (line.score() == null || line.score().compareTo(BigDecimal.ZERO) < 0
                        || line.score().compareTo(tc.maxScore()) > 0) {
                    throw new BusinessException("Điểm của tiêu chí '" + tc.name() + "' phải nằm trong khoảng 0 đến " + tc.maxScore() + ".");
                }
            }
            if (submit) {
                if (TrackingCalculations.totalWeight(criteria).compareTo(TrackingCalculations.HUNDRED) != 0) {
                    throw new BusinessException("Tổng trọng số tiêu chí của đợt chưa bằng 100%, không thể nộp phiếu điểm.");
                }
                if (seen.size() != criteria.size()) {
                    throw new BusinessException("Cần chấm đủ tất cả " + criteria.size() + " tiêu chí trước khi nộp phiếu điểm.");
                }
            }

            String status = submit ? "DA_NOP" : "NHAP";
            Long existingId = findEditableSheetId(c, dossierId, actorAccountId, "CHAM_DIEM");
            long sheetId;
            if (existingId != null) {
                sheetId = existingId;
                try (var p = stmt(c, """
                    UPDATE phieu_danh_gia SET nhan_xet_chung=?, ngay_nop=CURRENT_TIMESTAMP, trang_thai=?
                    WHERE id_phieu=?
                    """, generalComment, status, sheetId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = c.prepareStatement("""
                    INSERT INTO phieu_danh_gia (id_ho_so, id_nguoi_danh_gia, loai_phieu, nhan_xet_chung, ngay_nop, trang_thai)
                    VALUES (?, ?, 'CHAM_DIEM', ?, CURRENT_TIMESTAMP, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, dossierId);
                    p.setLong(2, actorAccountId);
                    p.setString(3, generalComment);
                    p.setString(4, status);
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không đọc được mã phiếu chấm điểm.");
                        sheetId = keys.getLong(1);
                    }
                }
            }
            for (ScoreLineDraft line : scores) {
                try (var p = stmt(c, """
                    INSERT INTO diem_theo_tieu_chi (id_phieu, id_tieu_chi, diem, nhan_xet)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE diem=VALUES(diem), nhan_xet=VALUES(nhan_xet)
                    """, sheetId, line.criterionId(), line.score().setScale(2, RoundingMode.HALF_UP),
                        line.comment() == null ? "" : line.comment())) {
                    p.executeUpdate();
                }
            }
            EvaluationSheet saved = fetchEvaluations(c, dossierId).stream().filter(s -> s.id() == sheetId).findFirst()
                    .orElseThrow(() -> new SQLException("Không đọc lại được phiếu chấm điểm."));
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "DANH_GIA", "LAP_PHIEU_DIEM",
                    "", status, "Điểm quy đổi: " + saved.computedScore());
            return saved;
        });
    }

    @Override
    public InternshipResult unitConfirmResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireCanUnitConfirm(c, actorAccountId, ctx);
        var summary=pipeline.read(c,WorkflowPipeline.dossier(dossierId));if(summary.get("managerSummary").isBlank())throw new BusinessException("Người quản lý phải tổng hợp đánh giá trước khi đơn vị xác nhận.");
            vn.quanlythuctap.server.model.WorkflowEvidence.require(workflow,c,WorkflowPipeline.dossier(dossierId),note);
            requireConfirmedOutline(c,dossierId);
            var schedule=fetchSchedules(c,dossierId,LocalDate.now()).stream().filter(s->!s.status().equals("HUY")).toList();
            if(schedule.isEmpty()||schedule.stream().anyMatch(s->!s.status().equals("HOAN_THANH")))throw new BusinessException("Lịch biểu phải hoàn thành trước khi đơn vị xác nhận kết quả.");
            var logs=fetchLogs(c,dossierId);if(logs.isEmpty()||logs.stream().anyMatch(l->l.confirmedById()==null))throw new BusinessException("Nhật ký phải được xác nhận đầy đủ trước khi đơn vị xác nhận kết quả.");
            List<EvaluationSheet> all = fetchEvaluations(c, dossierId);
            EvaluationSheet commentSheet = all.stream()
                    .filter(s -> "NHAN_XET".equals(s.sheetType()) && ("DA_NOP".equals(s.status()) || "DA_XAC_NHAN".equals(s.status())))
                    .findFirst().orElse(null);
            EvaluationSheet scoreSheet = all.stream()
                    .filter(s -> "CHAM_DIEM".equals(s.sheetType()) && ("DA_NOP".equals(s.status()) || "DA_XAC_NHAN".equals(s.status())))
                    .findFirst().orElse(null);
            if (commentSheet == null || scoreSheet == null) {
                throw new BusinessException("Cần đủ cả Phiếu nhận xét và Phiếu chấm điểm đã nộp trước khi đơn vị xác nhận hoàn thành.");
            }
            List<RubricCriterion> criteria = fetchCriteria(c, ctx.roundId());
            if (scoreSheet.scores().size() != criteria.size()
                    || TrackingCalculations.totalWeight(criteria).compareTo(TrackingCalculations.HUNDRED) != 0) {
                throw new BusinessException("Phiếu chấm điểm chưa đầy đủ tiêu chí hợp lệ của đợt.");
            }
            BigDecimal finalScore = scoreSheet.computedScore();
            String conclusion = TrackingCalculations.conclusion(finalScore);

            InternshipResult existing = fetchResult(c, dossierId);
            if (existing != null && ("CHO_GHI_NHAN".equals(existing.status()) || "DA_GHI_NHAN".equals(existing.status()))) {
                throw new BusinessException("Kết quả đã qua bước duyệt Khoa hoặc đã ghi nhận, không thể xác nhận lại tại đơn vị.");
            }
            try (var p = stmt(c, "UPDATE phieu_danh_gia SET trang_thai='DA_XAC_NHAN' WHERE id_phieu IN (?, ?)",
                    commentSheet.id(), scoreSheet.id())) {
                p.executeUpdate();
            }
            String oldStatus = existing == null ? "" : existing.status();
            try (var p = stmt(c, """
                INSERT INTO ket_qua_thuc_tap
                  (id_ho_so, diem_tong_ket, ket_luan, id_don_vi_xac_nhan, ngay_xac_nhan, trang_thai)
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, 'CHO_PHE_DUYET_KHOA')
                ON DUPLICATE KEY UPDATE
                  diem_tong_ket=VALUES(diem_tong_ket), ket_luan=VALUES(ket_luan),
                  id_don_vi_xac_nhan=VALUES(id_don_vi_xac_nhan), ngay_xac_nhan=CURRENT_TIMESTAMP,
                  id_khoa_phe_duyet=NULL, ngay_phe_duyet=NULL, id_dt_ghi_nhan=NULL, ngay_ghi_nhan=NULL,
                  trang_thai='CHO_PHE_DUYET_KHOA'
                """, dossierId, finalScore, conclusion, actorAccountId)) {
                p.executeUpdate();
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "DON_VI_XAC_NHAN",
                    oldStatus, "CHO_PHE_DUYET_KHOA", note == null ? "" : note);
            var process=pipeline.read(c,WorkflowPipeline.dossier(dossierId));
            pipeline.save(c,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(workflow,process,actorAccountId,"DON_VI_XAC_NHAN","GIAO_VU",ctx.departmentId(),null,note,"",java.util.Map.of("confirmation",java.util.UUID.randomUUID().toString(),"finalChecklistFor","","specialistFinalFor","","stage","GIAO_VU_KIEM_TRA_CUOI_KY")));
            return fetchResult(c, dossierId);
        });
    }

    @Override
    public void facultyReviewResult(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException {
        inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireDepartmentRole(c, actorAccountId, ctx.departmentId(), "PHO_KHOA");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
                throw new BusinessException("Chỉ rà soát chuyên môn khi kết quả đang chờ Khoa phê duyệt.");
            }
            var process=pipeline.read(c,WorkflowPipeline.dossier(dossierId));
            WorkflowIntegrity.finalSnapshot(workflow,dossierId,process);
        if(process.get("confirmation").isBlank()||!process.get("confirmation").equals(process.get("finalChecklistFor")))throw new BusinessException("Giáo vụ phải xác nhận đủ checklist hồ sơ cuối kỳ của lần xác nhận đơn vị hiện tại.");
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "RA_SOAT_CHUYEN_MON",
                    existing.status(), existing.status(), comment);
            pipeline.save(c,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(workflow,process,actorAccountId,"PHO_KHOA_THAM_DINH_KET_QUA","TRUONG_KHOA",ctx.departmentId(),null,comment,"",java.util.Map.of("specialistFinalFor",process.get("confirmation"),"stage","CHO_KHOA_PHE_DUYET_KET_QUA")));
            return null;
        });
    }

    @Override
    public InternshipResult facultyApproveResult(long actorAccountId, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireDepartmentRole(c, actorAccountId, ctx.departmentId(), "TRUONG_KHOA");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || existing.unitConfirmedById() == null || !"CHO_PHE_DUYET_KHOA".equals(existing.status())) {
                throw new BusinessException("Chỉ được phê duyệt sau khi đơn vị thực tập đã xác nhận hoàn thành.");
            }
            if (existing.unitConfirmedAt() == null
                    || !hasDeputyDeanReview(c, dossierId, ctx.departmentId(), existing.unitConfirmedAt())) {
                throw new BusinessException("Phó khoa phải rà soát chuyên môn sau khi đơn vị xác nhận trước khi Trưởng khoa phê duyệt.");
            }
            var process=pipeline.read(c,WorkflowPipeline.dossier(dossierId));
            WorkflowIntegrity.finalSnapshot(workflow,dossierId,process);
        if(process.get("confirmation").isBlank()||!process.get("confirmation").equals(process.get("specialistFinalFor")))throw new BusinessException("Bộ hồ sơ cuối kỳ chưa được Giáo vụ kiểm tra và Phó khoa thẩm định theo lần xác nhận hiện tại.");
            String nextStatus = approve ? "CHO_GHI_NHAN" : "TRA_LAI";
            if (approve) {
                try (var p = stmt(c, """
                    UPDATE ket_qua_thuc_tap
                    SET id_khoa_phe_duyet=?, ngay_phe_duyet=CURRENT_TIMESTAMP, trang_thai='CHO_GHI_NHAN'
                    WHERE id_ho_so=?
                    """, actorAccountId, dossierId)) {
                    p.executeUpdate();
                }
            } else {
                try (var p = stmt(c, """
                    UPDATE ket_qua_thuc_tap
                    SET id_khoa_phe_duyet=NULL, ngay_phe_duyet=NULL, trang_thai='TRA_LAI'
                    WHERE id_ho_so=?
                    """, dossierId)) {
                    p.executeUpdate();
                }
            }
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA",
                    approve ? "KHOA_PHE_DUYET" : "KHOA_TRA_LAI", existing.status(), nextStatus, reason == null ? "" : reason);
            pipeline.save(c,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(workflow,process,actorAccountId,approve?"KHOA_PHE_DUYET_KET_QUA":"KHOA_TRA_LAI_KET_QUA",approve?"NHAN_VIEN_DAO_TAO":"GIAO_VU",approve?null:ctx.departmentId(),null,reason,"",java.util.Map.of("stage",approve?"CHO_DAO_TAO_GHI_NHAN":"GIAO_VU_KIEM_TRA_CUOI_KY","managerSummary",approve?process.get("managerSummary"):"","confirmation",approve?process.get("confirmation"):"","finalChecklistFor",approve?process.get("finalChecklistFor"):"","specialistFinalFor",approve?process.get("specialistFinalFor"):"")));
            return fetchResult(c, dossierId);
        });
    }

    @Override
    public InternshipResult academicRecordResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return inTx(c -> {
            DossierContext ctx = loadDossier(c, dossierId, true);
            requireGlobalRole(c, actorAccountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI");
            InternshipResult existing = fetchResult(c, dossierId);
            if (existing == null || existing.unitConfirmedById() == null
                    || existing.facultyApprovedById() == null || !"CHO_GHI_NHAN".equals(existing.status())) {
                throw new BusinessException("Không thể ghi nhận kết quả học vụ khi chưa có xác nhận đơn vị và phê duyệt của Khoa.");
            }
            try (var p = stmt(c, """
                UPDATE ket_qua_thuc_tap
                SET id_dt_ghi_nhan=?, ngay_ghi_nhan=CURRENT_TIMESTAMP, trang_thai='DA_GHI_NHAN'
                WHERE id_ho_so=?
                """, actorAccountId, dossierId)) {
                p.executeUpdate();
            }
            try (var p = stmt(c, "UPDATE ho_so_thuc_tap SET trang_thai='HOAN_THANH' WHERE id_ho_so=?", dossierId)) {
                p.executeUpdate();
            }
            var process=pipeline.read(c,WorkflowPipeline.dossier(dossierId));
            pipeline.save(c,WorkflowPipeline.dossier(dossierId),WorkflowFlow.move(workflow,process,actorAccountId,"DAO_TAO_GHI_NHAN","SINH_VIEN",null,ctx.studentAccountId(),note,"",java.util.Map.of("stage","DA_CONG_NHAN")));
            writeHistory(c, dossierId, ctx.roundId(), actorAccountId, "KET_QUA", "DAO_TAO_GHI_NHAN",
                    "CHO_GHI_NHAN", "DA_GHI_NHAN", note == null ? "" : note);
            return fetchResult(c, dossierId);
        });
    }

    private boolean hasDeputyDeanReview(Connection c, long dossierId, long departmentId, LocalDateTime after)
            throws SQLException {
        try (var p = stmt(c, """
                SELECT 1
                FROM lich_su_xu_ly l
                JOIN vai_tro_theo_pham_vi v ON v.id_tai_khoan = l.id_nguoi_xu_ly
                WHERE l.id_ho_so = ? AND l.buoc_xu_ly = 'KET_QUA'
                  AND l.hanh_dong = 'RA_SOAT_CHUYEN_MON'
                  AND l.thoi_gian >= ? AND v.ma_vai_tro = 'PHO_KHOA' AND v.id_don_vi = ?
                  AND v.hieu_luc_tu <= DATE(l.thoi_gian)
                  AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den >= DATE(l.thoi_gian))
                LIMIT 1
                """, dossierId, Timestamp.valueOf(after), departmentId); var r = p.executeQuery()) {
            return r.next();
        }
    }

    private DossierContext loadDossier(Connection c, long dossierId, boolean lock) throws SQLException, BusinessException {
        String sql = """
            SELECT h.id_ho_so, d.id_dot, d.id_khoa, s.id_tai_khoan, h.id_don_vi_tt, h.id_gvhd,
                   h.trang_thai, h.ngay_bat_dau_thuc_te, h.ngay_ket_thuc_thuc_te, d.ngay_bat_dau, d.ngay_ket_thuc
            FROM ho_so_thuc_tap h
            JOIN xet_dieu_kien x ON x.id_xet = h.id_xet
            JOIN sinh_vien s ON s.id_sinh_vien = x.id_sinh_vien
            JOIN ke_hoach_va_dot_thuc_tap d ON d.id_dot = x.id_dot
            WHERE h.id_ho_so = ?
            """ + (lock ? " FOR UPDATE" : "");
        try (var p = stmt(c, sql, dossierId); var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
            return new DossierContext(r.getLong(1), r.getLong(2), r.getLong(3), r.getLong(4),
                    nullableLong(r, 5), nullableLong(r, 6), r.getString(7),
                    toLocalDate(r.getDate(8)), toLocalDate(r.getDate(9)),
                    toLocalDate(r.getDate(10)), toLocalDate(r.getDate(11)));
        }
    }

    private long requireConfirmedOutline(Connection c, long dossierId) throws SQLException, BusinessException {
        try (var p = stmt(c, "SELECT id_de_cuong, trang_thai FROM de_cuong_thuc_tap WHERE id_ho_so = ? FOR UPDATE",
                dossierId); var r = p.executeQuery()) {
            if (!r.next() || !"DA_XAC_NHAN".equals(r.getString(2))) {
                throw new BusinessException("Hồ sơ chưa có đề cương được xác nhận để lập lịch biểu.");
            }
            return r.getLong(1);
        }
    }

    private List<ScheduleItem> fetchSchedules(Connection c, long dossierId, LocalDate today) throws SQLException {
        return query(c, """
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

    private List<LogItem> fetchLogs(Connection c, long dossierId) throws SQLException {
        return query(c, """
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
                toLocalDateTime(r.getTimestamp(9)), toLocalDateTime(r.getTimestamp(10)),
                r.getString(11), r.getString(12), nullableLong(r, 13), r.getString(14),
                toLocalDateTime(r.getTimestamp(15))), dossierId);
    }

    private List<IncidentItem> fetchIncidents(Connection c, long dossierId) throws SQLException {
        return query(c, """
            SELECT sc.id_su_co, sc.id_ho_so, sc.id_nguoi_bao, tb.ho_ten,
                   sc.id_nguoi_xu_ly, COALESCE(tx.ho_ten, ''), sc.loai_su_kien,
                   sc.noi_dung, sc.huong_xu_ly, sc.trang_thai, sc.ngay_ghi_nhan
            FROM su_co_va_giam_sat sc
            JOIN tai_khoan tb ON tb.id_tai_khoan = sc.id_nguoi_bao
            LEFT JOIN tai_khoan tx ON tx.id_tai_khoan = sc.id_nguoi_xu_ly
            WHERE sc.id_ho_so = ?
            ORDER BY sc.ngay_ghi_nhan DESC, sc.id_su_co DESC
            """, r -> new IncidentItem(
                r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4),
                nullableLong(r, 5), r.getString(6), r.getString(7), r.getString(8),
                r.getString(9), r.getString(10), r.getTimestamp(11).toLocalDateTime()), dossierId);
    }

    private List<RubricCriterion> fetchCriteria(Connection c, long roundId) throws SQLException {
        return query(c, """
            SELECT id_tieu_chi, id_dot, ten_tieu_chi, diem_toi_da, trong_so, thu_tu
            FROM tieu_chi_cham_diem WHERE id_dot = ? ORDER BY thu_tu ASC, id_tieu_chi ASC
            """, r -> new RubricCriterion(r.getLong(1), r.getLong(2), r.getString(3),
                r.getBigDecimal(4), r.getBigDecimal(5), r.getInt(6)), roundId);
    }

    private List<EvaluationSheet> fetchEvaluations(Connection c, long dossierId) throws SQLException {
        record SheetRow(long id, long dossierId, long evaluatorId, String evaluatorName,
                        String sheetType, String comment, LocalDateTime submittedAt, String status) {}
        List<SheetRow> rows = query(c, """
            SELECT p.id_phieu, p.id_ho_so, p.id_nguoi_danh_gia, t.ho_ten,
                   p.loai_phieu, p.nhan_xet_chung, p.ngay_nop, p.trang_thai
            FROM phieu_danh_gia p
            JOIN tai_khoan t ON t.id_tai_khoan = p.id_nguoi_danh_gia
            WHERE p.id_ho_so = ?
            ORDER BY p.ngay_nop DESC, p.id_phieu DESC
            """, r -> new SheetRow(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4),
                r.getString(5), r.getString(6), r.getTimestamp(7).toLocalDateTime(), r.getString(8)), dossierId);

        List<EvaluationSheet> out = new ArrayList<>();
        for (SheetRow row : rows) {
            if ("NHAN_XET".equals(row.sheetType())) {
                out.add(new EvaluationSheet(row.id(), row.dossierId(), row.evaluatorId(), row.evaluatorName(),
                        row.sheetType(), row.comment(), row.submittedAt(), row.status(), null, List.of()));
            } else {
                List<ScoreLine> lines = query(c, """
                    SELECT dt.id_tieu_chi, tc.ten_tieu_chi, tc.diem_toi_da, tc.trong_so, dt.diem, dt.nhan_xet
                    FROM diem_theo_tieu_chi dt
                    JOIN tieu_chi_cham_diem tc ON tc.id_tieu_chi = dt.id_tieu_chi
                    WHERE dt.id_phieu = ?
                    ORDER BY tc.thu_tu ASC, tc.id_tieu_chi ASC
                    """, r -> new ScoreLine(r.getLong(1), r.getString(2), r.getBigDecimal(3),
                        r.getBigDecimal(4), r.getBigDecimal(5), r.getString(6)), row.id());
                out.add(new EvaluationSheet(row.id(), row.dossierId(), row.evaluatorId(), row.evaluatorName(),
                        row.sheetType(), row.comment(), row.submittedAt(), row.status(),
                        TrackingCalculations.computeWeightedScore(lines), List.copyOf(lines)));
            }
        }
        return List.copyOf(out);
    }

    private InternshipResult fetchResult(Connection c, long dossierId) throws SQLException {
        return query(c, """
            SELECT k.id_ket_qua, k.id_ho_so, k.diem_tong_ket, k.ket_luan,
                   k.id_don_vi_xac_nhan, COALESCE(tdv.ho_ten, ''), k.ngay_xac_nhan,
                   k.id_khoa_phe_duyet, COALESCE(tkh.ho_ten, ''), k.ngay_phe_duyet,
                   k.id_dt_ghi_nhan, COALESCE(tdt.ho_ten, ''), k.ngay_ghi_nhan,
                   k.trang_thai
            FROM ket_qua_thuc_tap k
            LEFT JOIN tai_khoan tdv ON tdv.id_tai_khoan = k.id_don_vi_xac_nhan
            LEFT JOIN tai_khoan tkh ON tkh.id_tai_khoan = k.id_khoa_phe_duyet
            LEFT JOIN tai_khoan tdt ON tdt.id_tai_khoan = k.id_dt_ghi_nhan
            WHERE k.id_ho_so = ?
            """, r -> new InternshipResult(
                r.getLong(1), r.getLong(2), r.getBigDecimal(3), r.getString(4),
                nullableLong(r, 5), r.getString(6), toLocalDateTime(r.getTimestamp(7)),
                nullableLong(r, 8), r.getString(9), toLocalDateTime(r.getTimestamp(10)),
                nullableLong(r, 11), r.getString(12), toLocalDateTime(r.getTimestamp(13)),
                r.getString(14)), dossierId).stream().findFirst().orElse(null);
    }

    private boolean hasSubmittedSheet(Connection c, long dossierId, String sheetType) throws SQLException {
        try (var p = stmt(c, """
            SELECT 1 FROM phieu_danh_gia
            WHERE id_ho_so=? AND loai_phieu=? AND trang_thai IN ('DA_NOP','DA_XAC_NHAN') LIMIT 1
            """, dossierId, sheetType); var r = p.executeQuery()) {
            return r.next();
        }
    }

    private Long findEditableSheetId(Connection c, long dossierId, long evaluatorId, String sheetType) throws SQLException {
        try (var p = stmt(c, """
            SELECT id_phieu FROM phieu_danh_gia
            WHERE id_ho_so=? AND id_nguoi_danh_gia=? AND loai_phieu=? AND trang_thai <> 'DA_XAC_NHAN'
            ORDER BY id_phieu DESC LIMIT 1 FOR UPDATE
            """, dossierId, evaluatorId, sheetType); var r = p.executeQuery()) {
            return r.next() ? r.getLong(1) : null;
        }
    }

    private void ensureResultEditable(Connection c, long dossierId) throws SQLException, BusinessException {
        InternshipResult res = fetchResult(c, dossierId);
        if (res != null && !"TRA_LAI".equals(res.status())) {
            throw new BusinessException("Hồ sơ đã được Khoa phê duyệt kết quả, không thể sửa phiếu đánh giá.");
        }
    }

    private void requireActiveAccount(Connection c, long accountId) throws SQLException, BusinessException {
        try (var p = stmt(c, "SELECT 1 FROM tai_khoan WHERE id_tai_khoan=? AND trang_thai='HOAT_DONG'", accountId);
             var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Tài khoản không hợp lệ hoặc đã bị khóa.");
        }
    }

    private void requireStaffAccount(Connection c, long accountId) throws SQLException, BusinessException {
        try (var p = stmt(c, "SELECT 1 FROM tai_khoan WHERE id_tai_khoan=? AND trang_thai='HOAT_DONG' AND ma_vai_tro<>'SINH_VIEN'", accountId);
             var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Người được giao xử lý không hợp lệ.");
        }
    }

    private void requireCanView(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (ctx.studentAccountId() == accountId) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (hasGlobalRole(c, accountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO",
                "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "BAN_GIAM_HIEU", "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, ctx.departmentId(), "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU")) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(),
                "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN")) return;
        throw new BusinessException("Bạn không có quyền truy cập hồ sơ này.");
    }

    private void requireCanManageSchedule(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(), "DON_VI_THUC_TAP")) return;
        throw new BusinessException("Chỉ người quản lý thực tập hoặc người hướng dẫn được phân công mới được lập lịch biểu.");
    }

    private void requireCanEvaluate(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(), "DON_VI_THUC_TAP")) return;
        throw new BusinessException("Chỉ người được phân công đánh giá thuộc đơn vị/hồ sơ mới được lập phiếu.");
    }

    private void requireCanUnitConfirm(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if(!ctx.status().equals("DANG_THUC_TAP"))throw new BusinessException("Hồ sơ phải đang thực tập để xác nhận hoàn thành.");
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(),
                "DON_VI_THUC_TAP")) return;

        throw new BusinessException("Chỉ đại diện có thẩm quyền của đơn vị thực tập mới được xác nhận hoàn thành.");
    }

    private void requireFacultyOrAcademicRole(Connection c, long accountId, long departmentId) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, departmentId, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU")) return;
        throw new BusinessException("Chỉ Khoa phụ trách hoặc Phòng Đào tạo mới được cấu hình tiêu chí chấm điểm.");
    }

    private void requireDepartmentRole(Connection c, long accountId, long departmentId, String... roles)
            throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, departmentId, roles)) return;
        throw new BusinessException("Bạn không có quyền xử lý hồ sơ thuộc Khoa này.");
    }

    private void requireGlobalRole(Connection c, long accountId, String... roles) throws SQLException, BusinessException {
        if (!hasGlobalRole(c, accountId, roles)) throw new BusinessException("Bạn không có quyền thực hiện thao tác này.");
    }

    private boolean isAssignedSupervisor(Connection c, long accountId, DossierContext ctx) throws SQLException {
        if (ctx.advisorAccountId() != null && ctx.advisorAccountId() == accountId) return true;
        try (var p = stmt(c, """
            SELECT 1 FROM nguoi_phu_trach_ho_so p
            WHERE p.id_ho_so = ? AND p.id_tai_khoan = ?
              AND p.vai_tro_thuc_tap IN ('NGUOI_HUONG_DAN','NGUOI_QUAN_LY_THUC_TAP','GIANG_VIEN_HUONG_DAN')
            """ + ACTIVE_ASSIGNMENT + " LIMIT 1", ctx.dossierId(), accountId); var r = p.executeQuery()) {
            return r.next();
        }
    }

    private boolean hasGlobalRole(Connection c, long accountId, String... roles) throws SQLException {
        String marks = String.join(",", java.util.Collections.nCopies(roles.length, "?"));
        try (var p = c.prepareStatement("""
            SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan = v.id_tai_khoan
            WHERE v.id_tai_khoan = ? AND t.trang_thai = 'HOAT_DONG' AND v.ma_vai_tro IN (%s)
            """.formatted(marks) + ACTIVE_ROLE + " LIMIT 1")) {
            p.setLong(1, accountId);
            for (int i = 0; i < roles.length; i++) p.setString(i + 2, roles[i]);
            try (var r = p.executeQuery()) { return r.next(); }
        }
    }

    private boolean hasDepartmentRole(Connection c, long accountId, long departmentId, String... roles) throws SQLException {
        String marks = String.join(",", java.util.Collections.nCopies(roles.length, "?"));
        try (var p = c.prepareStatement("""
            SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan = v.id_tai_khoan
            WHERE v.id_tai_khoan = ? AND t.trang_thai = 'HOAT_DONG' AND v.id_don_vi = ?
              AND v.ma_vai_tro IN (%s)
            """.formatted(marks) + ACTIVE_ROLE + " LIMIT 1")) {
            p.setLong(1, accountId);
            p.setLong(2, departmentId);
            for (int i = 0; i < roles.length; i++) p.setString(i + 3, roles[i]);
            try (var r = p.executeQuery()) { return r.next(); }
        }
    }

    private boolean hasUnitRole(Connection c, long accountId, long unitId, String... roles) throws SQLException {
        String marks = String.join(",", java.util.Collections.nCopies(roles.length, "?"));
        try (var p = c.prepareStatement("""
            SELECT 1 FROM vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan = v.id_tai_khoan
            WHERE v.id_tai_khoan = ? AND t.trang_thai = 'HOAT_DONG' AND v.id_don_vi_tt = ?
              AND v.ma_vai_tro IN (%s)
            """.formatted(marks) + ACTIVE_ROLE + " LIMIT 1")) {
            p.setLong(1, accountId);
            p.setLong(2, unitId);
            for (int i = 0; i < roles.length; i++) p.setString(i + 3, roles[i]);
            try (var r = p.executeQuery()) { return r.next(); }
        }
    }

    private boolean hasRole(Connection c, long accountId, String role) throws SQLException {
        return hasGlobalRole(c, accountId, role);
    }

    private boolean hasAnyStaffRole(Connection c, long accountId) throws SQLException {
        try (var p = stmt(c, """
            SELECT 1 FROM vai_tro_theo_pham_vi v
            WHERE v.id_tai_khoan = ? AND v.ma_vai_tro <> 'SINH_VIEN'
            """ + ACTIVE_ROLE + " LIMIT 1", accountId); var r = p.executeQuery()) {
            return r.next();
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

    private static void writeHistory(Connection c, Long dossierId, Long roundId, long actorId, String step, String action,
                                     String oldStatus, String newStatus, String reason) throws SQLException {
        try (var p = c.prepareStatement("""
            INSERT INTO lich_su_xu_ly
              (id_ho_so, id_dot, id_nguoi_xu_ly, buoc_xu_ly, hanh_dong, trang_thai_cu, trang_thai_moi,
               du_lieu_truoc, du_lieu_sau, ly_do, thoi_gian)
            VALUES (?, ?, ?, ?, ?, ?, ?, JSON_OBJECT('trang_thai', ?), JSON_OBJECT('trang_thai', ?), ?, CURRENT_TIMESTAMP)
            """)) {
            if (dossierId == null) p.setNull(1, Types.BIGINT); else p.setLong(1, dossierId);
            if (roundId == null) p.setNull(2, Types.BIGINT); else p.setLong(2, roundId);
            p.setLong(3, actorId);
            p.setString(4, step);
            p.setString(5, action);
            p.setString(6, oldStatus == null ? "" : oldStatus);
            p.setString(7, newStatus == null ? "" : newStatus);
            p.setString(8, oldStatus == null ? "" : oldStatus);
            p.setString(9, newStatus == null ? "" : newStatus);
            p.setString(10, reason == null ? "" : reason);
            p.executeUpdate();
        }
    }

    private static Long nullableLong(ResultSet r, int col) throws SQLException {
        long v = r.getLong(col);
        return r.wasNull() ? null : v;
    }

    private static LocalDate toLocalDate(Date d) { return d == null ? null : d.toLocalDate(); }
    private static LocalDateTime toLocalDateTime(Timestamp ts) { return ts == null ? null : ts.toLocalDateTime(); }
}
