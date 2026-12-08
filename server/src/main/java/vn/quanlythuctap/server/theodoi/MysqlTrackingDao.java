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

    record DossierContext(
            long dossierId, long roundId, long departmentId, long studentAccountId,
            Long organisationId, Long advisorAccountId, String status,
            LocalDate actualStart, LocalDate actualEnd, LocalDate roundStart, LocalDate roundEnd) {}

    @FunctionalInterface interface Mapper<T> { T map(ResultSet r) throws SQLException; }
    @FunctionalInterface interface TxWork<T> { T apply(Connection c) throws SQLException, BusinessException; }

    private final String url;
    private final String user;
    private final String password;
    private final WorkflowStore workflow;
    private final WorkflowPipeline pipeline;
    private final MysqlTrackingScheduleLogDao scheduleLogDao = new MysqlTrackingScheduleLogDao(this);
    private final MysqlTrackingIncidentDao incidentDao = new MysqlTrackingIncidentDao(this);
    private final MysqlTrackingEvaluationDao evaluationDao = new MysqlTrackingEvaluationDao(this, scheduleLogDao);

    MysqlTrackingDao(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.workflow=new MysqlStore(url,user,password);this.pipeline=workflow.pipeline();
    }

    WorkflowStore workflow() { return workflow; }
    WorkflowPipeline pipeline() { return pipeline; }

    Connection open() throws SQLException {
        return vn.quanlythuctap.server.monitoring.DbMonitor.connect(url, user, password, "TrackingDao");
    }

    static PreparedStatement stmt(Connection c, String sql, Object... args) throws SQLException {
        var p = c.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) p.setObject(i + 1, args[i]);
            return p;
        } catch (SQLException e) {
            p.close();
            throw e;
        }
    }

    <T> List<T> query(Connection c, String sql, Mapper<T> mapper, Object... args) throws SQLException {
        List<T> rows = new ArrayList<>();
        try (var p = stmt(c, sql, args); var r = p.executeQuery()) {
            while (r.next()) rows.add(mapper.map(r));
        }
        return rows;
    }

    <T> T inTx(TxWork<T> work) throws SQLException, BusinessException {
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
                List<ScheduleItem> sch = scheduleLogDao.fetchSchedules(c, row.dossierId(), today);
                int totalSch = sch.size();
                int compSch = (int) sch.stream().filter(s -> "HOAN_THANH".equals(s.status())).count();
                int overdueSch = (int) sch.stream().filter(ScheduleItem::overdue).count();

                List<LogItem> logItems = scheduleLogDao.fetchLogs(c, row.dossierId());
                AttendanceSummary att = TrackingCalculations.summarizeAttendance(logItems);

                List<IncidentItem> incItems = fetchIncidents(c, row.dossierId());
                int openInc = (int) incItems.stream().filter(i -> "MO".equals(i.status())).count();
                int inProgInc = (int) incItems.stream().filter(i -> "DANG_XU_LY".equals(i.status())).count();
                int resInc = (int) incItems.stream().filter(i -> "DA_XU_LY".equals(i.status())).count();

                boolean hasComment = evaluationDao.hasSubmittedSheet(c, row.dossierId(), "NHAN_XET");
                boolean hasScore = evaluationDao.hasSubmittedSheet(c, row.dossierId(), "CHAM_DIEM");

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
        return scheduleLogDao.listSchedules(actorAccountId, dossierId);
    }

    @Override
    public ScheduleItem createSchedule(long actorAccountId, long dossierId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return scheduleLogDao.createSchedule(actorAccountId, dossierId, draft);
    }

    @Override
    public ScheduleItem updateSchedule(long actorAccountId, long scheduleId, ScheduleDraft draft)
            throws SQLException, BusinessException {
        return scheduleLogDao.updateSchedule(actorAccountId, scheduleId, draft);
    }

    @Override
    public DossierLogsView listLogsAndAttendance(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        return scheduleLogDao.listLogsAndAttendance(actorAccountId, dossierId);
    }

    @Override
    public LogItem createLog(long actorAccountId, long dossierId, LogDraft draft)
            throws SQLException, BusinessException {
        return scheduleLogDao.createLog(actorAccountId, dossierId, draft);
    }

    @Override
    public LogItem updateLog(long actorAccountId, long logId, LogDraft draft) throws SQLException, BusinessException {
        return scheduleLogDao.updateLog(actorAccountId, logId, draft);
    }

    @Override
    public LogItem confirmLog(long actorAccountId, long logId, String attendanceStatus, String comment)
            throws SQLException, BusinessException {
        return scheduleLogDao.confirmLog(actorAccountId, logId, attendanceStatus, comment);
    }

    @Override
    public List<IncidentItem> listIncidents(long actorAccountId, long dossierId) throws SQLException, BusinessException {
        return incidentDao.listIncidents(actorAccountId, dossierId);
    }

    @Override
    public IncidentItem createIncident(long actorAccountId, long dossierId, IncidentDraft draft)
            throws SQLException, BusinessException {
        return incidentDao.createIncident(actorAccountId, dossierId, draft);
    }

    @Override
    public IncidentItem updateIncident(long actorAccountId, long incidentId, IncidentUpdate update)
            throws SQLException, BusinessException {
        return incidentDao.updateIncident(actorAccountId, incidentId, update);
    }

    @Override
    public List<HistoryItem> listDossierHistory(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        return incidentDao.listDossierHistory(actorAccountId, dossierId);
    }

    @Override
    public List<RubricCriterion> listRubricCriteria(long actorAccountId, long roundId)
            throws SQLException, BusinessException {
        return evaluationDao.listRubricCriteria(actorAccountId, roundId);
    }

    @Override
    public List<RubricCriterion> saveRubricCriteria(long actorAccountId, long roundId, List<RubricCriterionDraft> criteria)
            throws SQLException, BusinessException {
        return evaluationDao.saveRubricCriteria(actorAccountId, roundId, criteria);
    }

    @Override
    public EvaluationBundle getEvaluationBundle(long actorAccountId, long dossierId)
            throws SQLException, BusinessException {
        return evaluationDao.getEvaluationBundle(actorAccountId, dossierId);
    }

    @Override
    public EvaluationSheet saveCommentSheet(long actorAccountId, long dossierId, String generalComment, boolean submit)
            throws SQLException, BusinessException {
        return evaluationDao.saveCommentSheet(actorAccountId, dossierId, generalComment, submit);
    }

    @Override
    public EvaluationSheet saveScoreSheet(long actorAccountId, long dossierId, String generalComment,
                                          boolean submit, List<ScoreLineDraft> scores)
            throws SQLException, BusinessException {
        return evaluationDao.saveScoreSheet(actorAccountId, dossierId, generalComment, submit, scores);
    }

    @Override
    public InternshipResult unitConfirmResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return evaluationDao.unitConfirmResult(actorAccountId, dossierId, note);
    }

    @Override
    public void facultyReviewResult(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException {
        evaluationDao.facultyReviewResult(actorAccountId, dossierId, comment);
    }

    @Override
    public InternshipResult facultyApproveResult(long actorAccountId, long dossierId, boolean approve, String reason)
            throws SQLException, BusinessException {
        return evaluationDao.facultyApproveResult(actorAccountId, dossierId, approve, reason);
    }

    @Override
    public InternshipResult academicRecordResult(long actorAccountId, long dossierId, String note)
            throws SQLException, BusinessException {
        return evaluationDao.academicRecordResult(actorAccountId, dossierId, note);
    }

    DossierContext loadDossier(Connection c, long dossierId, boolean lock) throws SQLException, BusinessException {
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

    List<IncidentItem> fetchIncidents(Connection c, long dossierId) throws SQLException {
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

    void requireActiveAccount(Connection c, long accountId) throws SQLException, BusinessException {
        try (var p = stmt(c, "SELECT 1 FROM tai_khoan WHERE id_tai_khoan=? AND trang_thai='HOAT_DONG'", accountId);
             var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Tài khoản không hợp lệ hoặc đã bị khóa.");
        }
    }

    void requireStaffAccount(Connection c, long accountId) throws SQLException, BusinessException {
        try (var p = stmt(c, "SELECT 1 FROM tai_khoan WHERE id_tai_khoan=? AND trang_thai='HOAT_DONG' AND ma_vai_tro<>'SINH_VIEN'", accountId);
             var r = p.executeQuery()) {
            if (!r.next()) throw new BusinessException("Người được giao xử lý không hợp lệ.");
        }
    }

    void requireCanView(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (ctx.studentAccountId() == accountId) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (hasGlobalRole(c, accountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO",
                "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "BAN_GIAM_HIEU", "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, ctx.departmentId(), "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU")) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(),
                "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN")) return;
        throw new BusinessException("Bạn không có quyền truy cập hồ sơ này.");
    }

    void requireCanManageSchedule(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(), "DON_VI_THUC_TAP")) return;
        throw new BusinessException("Chỉ người quản lý thực tập hoặc người hướng dẫn được phân công mới được lập lịch biểu.");
    }

    void requireCanEvaluate(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (isAssignedSupervisor(c, accountId, ctx)) return;
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(), "DON_VI_THUC_TAP")) return;
        throw new BusinessException("Chỉ người được phân công đánh giá thuộc đơn vị/hồ sơ mới được lập phiếu.");
    }

    void requireCanUnitConfirm(Connection c, long accountId, DossierContext ctx) throws SQLException, BusinessException {
        if(!ctx.status().equals("DANG_THUC_TAP"))throw new BusinessException("Hồ sơ phải đang thực tập để xác nhận hoàn thành.");
        if (ctx.organisationId() != null && hasUnitRole(c, accountId, ctx.organisationId(),
                "DON_VI_THUC_TAP")) return;

        throw new BusinessException("Chỉ đại diện có thẩm quyền của đơn vị thực tập mới được xác nhận hoàn thành.");
    }

    void requireFacultyOrAcademicRole(Connection c, long accountId, long departmentId) throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, departmentId, "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU")) return;
        throw new BusinessException("Chỉ Khoa phụ trách hoặc Phòng Đào tạo mới được cấu hình tiêu chí chấm điểm.");
    }

    void requireDepartmentRole(Connection c, long accountId, long departmentId, String... roles)
            throws SQLException, BusinessException {
        if (hasGlobalRole(c, accountId, "QUAN_TRI")) return;
        if (hasDepartmentRole(c, accountId, departmentId, roles)) return;
        throw new BusinessException("Bạn không có quyền xử lý hồ sơ thuộc Khoa này.");
    }

    void requireGlobalRole(Connection c, long accountId, String... roles) throws SQLException, BusinessException {
        if (!hasGlobalRole(c, accountId, roles)) throw new BusinessException("Bạn không có quyền thực hiện thao tác này.");
    }

    boolean isAssignedSupervisor(Connection c, long accountId, DossierContext ctx) throws SQLException {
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

    boolean hasRole(Connection c, long accountId, String role) throws SQLException {
        return hasGlobalRole(c, accountId, role);
    }

    boolean hasAnyStaffRole(Connection c, long accountId) throws SQLException {
        try (var p = stmt(c, """
            SELECT 1 FROM vai_tro_theo_pham_vi v
            WHERE v.id_tai_khoan = ? AND v.ma_vai_tro <> 'SINH_VIEN'
            """ + ACTIVE_ROLE + " LIMIT 1", accountId); var r = p.executeQuery()) {
            return r.next();
        }
    }

    static void writeHistory(Connection c, Long dossierId, Long roundId, long actorId, String step, String action,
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

    static Long nullableLong(ResultSet r, int col) throws SQLException {
        long v = r.getLong(col);
        return r.wasNull() ? null : v;
    }

    private static LocalDate toLocalDate(Date d) { return d == null ? null : d.toLocalDate(); }
    static LocalDateTime toLocalDateTime(Timestamp ts) { return ts == null ? null : ts.toLocalDateTime(); }
}
