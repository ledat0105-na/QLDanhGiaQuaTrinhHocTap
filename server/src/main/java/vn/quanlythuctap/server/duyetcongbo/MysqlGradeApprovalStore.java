package vn.quanlythuctap.server.duyetcongbo;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalCalculations.ScoreDistribution;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.ClassRosterStore.Enrollment;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;

/** Kho dữ liệu MySQL cho phân hệ Duyệt & Công bố (TRA-01..03), chỉ dùng SELECT/INSERT/UPDATE. */
final class MysqlGradeApprovalStore implements GradeApprovalStore {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<GradeComponent>> COMPONENTS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<BigDecimal>> SCORES_TYPE = new TypeReference<>() {};

    @FunctionalInterface private interface Mapper<T> { T map(ResultSet r) throws SQLException; }
    @FunctionalInterface private interface TxWork<T> { T apply(Connection c) throws SQLException, BusinessException; }

    private final String url;
    private final String user;
    private final String password;
    private final CourseClassStore courseClassStore;
    private final ClassRosterStore classRosterStore;

    MysqlGradeApprovalStore(String url, String user, String password,
                            CourseClassStore courseClassStore, ClassRosterStore classRosterStore) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.courseClassStore = courseClassStore;
        this.classRosterStore = classRosterStore;
    }

    private Connection open() throws SQLException {
        return vn.quanlythuctap.server.monitoring.DbMonitor.connect(url, user, password, "GradeApproval");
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
        List<T> out = new ArrayList<>();
        try (var p = stmt(c, sql, args); var r = p.executeQuery()) {
            while (r.next()) out.add(mapper.map(r));
        }
        return out;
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
    public List<GradeSheetSummary> listSheets(long actorAccountId, String actorRole, String status,
                                              Long semesterId, Long classId) throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        try (var c = open()) {
            StringBuilder sql = new StringBuilder("""
                SELECT b.id_bang_diem, lh.id_lop_hoc_phan, lh.ma_lop, hk.id_hoc_ky, hk.ma_hoc_ky, hk.ten_hoc_ky,
                       hp.id_hoc_phan, hp.ma_hoc_phan, hp.ten_hoc_phan, hp.so_tin_chi,
                       lh.id_giang_vien, COALESCE(gv.ho_ten, 'Chưa phân công'),
                       b.phien_ban, b.trang_thai,
                       b.id_nguoi_gui, tgui.ho_ten, b.thoi_gian_gui,
                       b.id_nguoi_duyet, COALESCE(tduyet.ho_ten, ''), b.thoi_gian_duyet,
                       b.id_nguoi_cong_bo, COALESCE(tcb.ho_ten, ''), b.thoi_gian_cong_bo,
                       b.ly_do_tra_lai, b.ghi_chu,
                       (SELECT COUNT(*) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem) AS student_cnt,
                       (SELECT COUNT(*) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem AND k.diem_tong_ket IS NOT NULL) AS graded_cnt,
                       (SELECT ROUND(AVG(k.diem_tong_ket), 2) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem AND k.diem_tong_ket IS NOT NULL) AS avg_score
                FROM bang_diem_lop b
                JOIN lop_hoc_phan lh ON lh.id_lop_hoc_phan = b.id_lop_hoc_phan
                JOIN hoc_ky hk ON hk.id_hoc_ky = lh.id_hoc_ky
                JOIN hoc_phan hp ON hp.id_hoc_phan = lh.id_hoc_phan
                LEFT JOIN tai_khoan gv ON gv.id_tai_khoan = lh.id_giang_vien
                JOIN tai_khoan tgui ON tgui.id_tai_khoan = b.id_nguoi_gui
                LEFT JOIN tai_khoan tduyet ON tduyet.id_tai_khoan = b.id_nguoi_duyet
                LEFT JOIN tai_khoan tcb ON tcb.id_tai_khoan = b.id_nguoi_cong_bo
                WHERE 1=1
                """);
            List<Object> params = new ArrayList<>();
            if (isTeacherOnly(actorRole)) {
                sql.append(" AND lh.id_giang_vien = ?");
                params.add(actorAccountId);
            }
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase("ALL")) {
                sql.append(" AND b.trang_thai = ?");
                params.add(status);
            }
            if (semesterId != null && semesterId > 0) {
                sql.append(" AND hk.id_hoc_ky = ?");
                params.add(semesterId);
            }
            if (classId != null && classId > 0) {
                sql.append(" AND lh.id_lop_hoc_phan = ?");
                params.add(classId);
            }
            sql.append(" ORDER BY b.thoi_gian_gui DESC, b.id_bang_diem DESC LIMIT 500");
            return query(c, sql.toString(), MysqlGradeApprovalStore::mapSummary, params.toArray());
        }
    }

    @Override
    public GradeSheetDetail getSheetDetail(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        try (var c = open()) {
            GradeSheetDetail detail = fetchDetail(c, sheetId);
            if (isTeacherOnly(actorRole) && !Objects.equals(detail.summary().teacherAccountId(), actorAccountId)) {
                throw new BusinessException("Giảng viên chỉ được xem bảng điểm của lớp mình phụ trách.");
            }
            return detail;
        }
    }

    @Override
    public GradeSheetDetail submitForApproval(long actorAccountId, String actorRole, SubmitSheetDraft draft)
            throws SQLException, BusinessException {
        if (!"GIANG_VIEN_HUONG_DAN".equals(actorRole)) {
            throw new BusinessException("Chỉ giảng viên phụ trách lớp mới được gửi duyệt bảng điểm.");
        }
        CourseClass cc = courseClassStore.find(draft.classId());
        if (cc == null) throw new BusinessException("Không tìm thấy lớp học phần #" + draft.classId() + ".");
        if (cc.teacher() == null || cc.teacher().accountId() != actorAccountId) {
            throw new BusinessException("Bạn không phải giảng viên phụ trách lớp " + cc.code() + ".");
        }
        List<GradeComponent> cleanComponents = draft.components().stream()
                .map(comp -> new GradeComponent(comp.name().trim(),
                        comp.maxScore().setScale(2, RoundingMode.HALF_UP),
                        comp.weight().setScale(2, RoundingMode.HALF_UP)))
                .toList();
        GradeApprovalCalculations.validateComponents(cleanComponents);

        List<Enrollment> activeRoster = classRosterStore.listActiveRegistrations(cc.id());
        if (activeRoster.isEmpty()) throw new BusinessException("Lớp học phần chưa có sinh viên đang học.");
        Map<Long, Enrollment> rosterByStudent = new LinkedHashMap<>();
        for (Enrollment e : activeRoster) rosterByStudent.put(e.studentId(), e);
        if (draft.rows() == null || draft.rows().isEmpty()) throw new BusinessException("Danh sách điểm không được trống.");

        record PreparedRow(Enrollment enrollment, List<BigDecimal> scores, BigDecimal total, String comment) {}
        List<PreparedRow> prepared = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (StudentScoreInput input : draft.rows()) {
            Enrollment e = rosterByStudent.get(input.studentId());
            if (e == null) throw new BusinessException("Sinh viên #" + input.studentId() + " không thuộc lớp " + cc.code() + ".");
            if (!seen.add(input.studentId())) throw new BusinessException("Trùng sinh viên trong bảng điểm: " + e.studentCode());
            List<BigDecimal> sc = input.scores().stream().map(v -> v == null ? null : v.setScale(2, RoundingMode.HALF_UP)).toList();
            BigDecimal total = GradeApprovalCalculations.computeTotalScore(cleanComponents, sc, true);
            prepared.add(new PreparedRow(e, sc, total, input.comment() == null ? "" : input.comment().trim()));
        }
        if (seen.size() != activeRoster.size()) {
            throw new BusinessException("Cần nhập đủ điểm cho tất cả " + activeRoster.size() + " sinh viên đang học trong lớp.");
        }

        String componentsJson = toJson(cleanComponents);
        String note = draft.note() == null ? "" : draft.note().trim();

        return inTx(c -> {
            try (var p = stmt(c, """
                SELECT 1 FROM bang_diem_lop WHERE id_lop_hoc_phan=? AND trang_thai IN ('CHO_DUYET','DA_DUYET') FOR UPDATE
                """, cc.id()); var r = p.executeQuery()) {
                if (r.next()) {
                    throw new BusinessException("Lớp " + cc.code() + " đang có bảng điểm chờ duyệt hoặc chờ công bố.");
                }
            }
            int nextVersion;
            try (var p = stmt(c, "SELECT COALESCE(MAX(phien_ban), 0) + 1 FROM bang_diem_lop WHERE id_lop_hoc_phan=? FOR UPDATE", cc.id());
                 var r = p.executeQuery()) {
                r.next();
                nextVersion = r.getInt(1);
            }
            long sheetId;
            try (var p = c.prepareStatement("""
                INSERT INTO bang_diem_lop
                  (id_lop_hoc_phan, phien_ban, trang_thai, co_cau_diem, id_nguoi_gui, thoi_gian_gui, ly_do_tra_lai, ghi_chu)
                VALUES (?, ?, 'CHO_DUYET', ?, ?, CURRENT_TIMESTAMP, '', ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
                p.setLong(1, cc.id());
                p.setInt(2, nextVersion);
                p.setString(3, componentsJson);
                p.setLong(4, actorAccountId);
                p.setString(5, note);
                p.executeUpdate();
                try (var keys = p.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã bảng điểm mới.");
                    sheetId = keys.getLong(1);
                }
            }
            for (PreparedRow row : prepared) {
                try (var p = stmt(c, """
                    INSERT INTO ket_qua_hoc_phan (id_bang_diem, id_dang_ky, id_sinh_vien, diem_thanh_phan, diem_tong_ket, nhan_xet)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, sheetId, row.enrollment().registrationId(), row.enrollment().studentId(),
                        toJson(row.scores()), row.total(), row.comment())) {
                    p.executeUpdate();
                }
            }
            writeHistory(c, sheetId, cc.id(), nextVersion, actorAccountId,
                    nextVersion == 1 ? "GUI_DUYET" : "GUI_LAI", "NHAP", "CHO_DUYET",
                    note.isBlank() ? "Gửi bảng điểm phiên bản " + nextVersion : note);
            return fetchDetail(c, sheetId);
        });
    }

    @Override
    public GradeSheetDetail approveSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        return inTx(c -> {
            long classId;
            int version;
            String oldStatus, oldNote;
            try (var p = stmt(c, """
                SELECT id_lop_hoc_phan, phien_ban, trang_thai, ghi_chu FROM bang_diem_lop WHERE id_bang_diem=? FOR UPDATE
                """, sheetId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy bảng điểm #" + sheetId + ".");
                classId = r.getLong(1);
                version = r.getInt(2);
                oldStatus = r.getString(3);
                oldNote = r.getString(4);
            }
            if (!"CHO_DUYET".equals(oldStatus)) {
                throw new BusinessException("Chỉ được duyệt bảng điểm đang ở trạng thái CHO_DUYET.");
            }
            try (var p = stmt(c, "SELECT 1 FROM ket_qua_hoc_phan WHERE id_bang_diem=? AND diem_tong_ket IS NULL LIMIT 1", sheetId);
                 var r = p.executeQuery()) {
                if (r.next()) throw new BusinessException("Bảng điểm còn sinh viên thiếu điểm tổng kết, không thể duyệt.");
            }
            String cleanNote = note == null || note.isBlank() ? oldNote : note.trim();
            try (var p = stmt(c, """
                UPDATE bang_diem_lop
                SET trang_thai='DA_DUYET', id_nguoi_duyet=?, thoi_gian_duyet=CURRENT_TIMESTAMP, ly_do_tra_lai='', ghi_chu=?
                WHERE id_bang_diem=?
                """, actorAccountId, cleanNote, sheetId)) {
                p.executeUpdate();
            }
            writeHistory(c, sheetId, classId, version, actorAccountId, "DUYET", "CHO_DUYET", "DA_DUYET",
                    cleanNote.isBlank() ? "Phòng Đào tạo đã duyệt bảng điểm" : cleanNote);
            return fetchDetail(c, sheetId);
        });
    }

    @Override
    public GradeSheetDetail returnSheet(long actorAccountId, String actorRole, long sheetId, String reason)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        if (reason == null || reason.isBlank()) {
            throw new BusinessException("Khi trả lại bảng điểm bắt buộc phải ghi rõ lý do.");
        }
        String cleanReason = reason.trim();
        return inTx(c -> {
            long classId;
            int version;
            String oldStatus;
            try (var p = stmt(c, "SELECT id_lop_hoc_phan, phien_ban, trang_thai FROM bang_diem_lop WHERE id_bang_diem=? FOR UPDATE",
                    sheetId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy bảng điểm #" + sheetId + ".");
                classId = r.getLong(1);
                version = r.getInt(2);
                oldStatus = r.getString(3);
            }
            if (!"CHO_DUYET".equals(oldStatus)) {
                throw new BusinessException("Chỉ được trả lại bảng điểm đang ở trạng thái CHO_DUYET.");
            }
            try (var p = stmt(c, """
                UPDATE bang_diem_lop
                SET trang_thai='TRA_LAI', id_nguoi_duyet=NULL, thoi_gian_duyet=NULL, ly_do_tra_lai=?
                WHERE id_bang_diem=?
                """, cleanReason, sheetId)) {
                p.executeUpdate();
            }
            writeHistory(c, sheetId, classId, version, actorAccountId, "TRA_LAI", "CHO_DUYET", "TRA_LAI", cleanReason);
            return fetchDetail(c, sheetId);
        });
    }

    @Override
    public GradeSheetDetail publishSheet(long actorAccountId, String actorRole, long sheetId, String note)
            throws SQLException, BusinessException {
        requireAcademicOffice(actorRole);
        return inTx(c -> {
            long classId;
            int version;
            String oldStatus, oldNote;
            try (var p = stmt(c, """
                SELECT id_lop_hoc_phan, phien_ban, trang_thai, ghi_chu FROM bang_diem_lop WHERE id_bang_diem=? FOR UPDATE
                """, sheetId); var r = p.executeQuery()) {
                if (!r.next()) throw new BusinessException("Không tìm thấy bảng điểm #" + sheetId + ".");
                classId = r.getLong(1);
                version = r.getInt(2);
                oldStatus = r.getString(3);
                oldNote = r.getString(4);
            }
            if (!"DA_DUYET".equals(oldStatus)) {
                throw new BusinessException("Chỉ được công bố bảng điểm đã ở trạng thái DA_DUYET.");
            }
            String cleanNote = note == null || note.isBlank() ? oldNote : note.trim();
            try (var p = stmt(c, """
                UPDATE bang_diem_lop
                SET trang_thai='DA_CONG_BO', id_nguoi_cong_bo=?, thoi_gian_cong_bo=CURRENT_TIMESTAMP, ghi_chu=?
                WHERE id_bang_diem=?
                """, actorAccountId, cleanNote, sheetId)) {
                p.executeUpdate();
            }
            writeHistory(c, sheetId, classId, version, actorAccountId, "CONG_BO", "DA_DUYET", "DA_CONG_BO",
                    cleanNote.isBlank() ? "Công bố bảng điểm phiên bản " + version : cleanNote);
            return fetchDetail(c, sheetId);
        });
    }

    @Override
    public List<GradeHistoryEntry> listSheetHistory(long actorAccountId, String actorRole, long sheetId)
            throws SQLException, BusinessException {
        GradeSheetDetail detail = getSheetDetail(actorAccountId, actorRole, sheetId);
        return detail.history();
    }

    @Override
    public List<GradeHistoryEntry> listClassHistory(long actorAccountId, String actorRole, long classId)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        CourseClass cc = courseClassStore.find(classId);
        if (cc == null) throw new BusinessException("Không tìm thấy lớp học phần #" + classId + ".");
        if (isTeacherOnly(actorRole) && (cc.teacher() == null || cc.teacher().accountId() != actorAccountId)) {
            throw new BusinessException("Bạn không có quyền xem lịch sử bảng điểm của lớp này.");
        }
        try (var c = open()) {
            return query(c, """
                SELECT l.id_lich_su_bd, l.id_bang_diem, l.id_lop_hoc_phan, l.phien_ban,
                       l.id_nguoi_thao_tac, t.ho_ten, l.hanh_dong, l.trang_thai_cu, l.trang_thai_moi,
                       l.ly_do, l.thoi_gian
                FROM lich_su_bang_diem l
                JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_thao_tac
                WHERE l.id_lop_hoc_phan = ?
                ORDER BY l.thoi_gian ASC, l.id_lich_su_bd ASC LIMIT 200
                """, MysqlGradeApprovalStore::mapHistory, classId);
        }
    }

    @Override
    public List<GradeSheetDetail> listPublishedSheets(long actorAccountId, String actorRole,
                                                      Long semesterId, Long classId)
            throws SQLException, BusinessException {
        List<GradeSheetSummary> summaries = listSheets(actorAccountId, actorRole, "DA_CONG_BO", semesterId, classId);
        List<GradeSheetDetail> out = new ArrayList<>();
        try (var c = open()) {
            for (GradeSheetSummary s : summaries) out.add(fetchDetail(c, s.id()));
        }
        return List.copyOf(out);
    }

    @Override
    public List<StudentPublishedGrade> listStudentPublishedGrades(long studentAccountId)
            throws SQLException, BusinessException {
        try (var c = open()) {
            return query(c, """
                SELECT b.id_bang_diem, b.phien_ban, lh.id_lop_hoc_phan, lh.ma_lop,
                       hk.ma_hoc_ky, hk.ten_hoc_ky, hp.ma_hoc_phan, hp.ten_hoc_phan, hp.so_tin_chi,
                       b.co_cau_diem, k.diem_thanh_phan, k.diem_tong_ket, k.nhan_xet,
                       b.thoi_gian_cong_bo, COALESCE(tcb.ho_ten, '')
                FROM ket_qua_hoc_phan k
                JOIN sinh_vien sv ON sv.id_sinh_vien = k.id_sinh_vien
                JOIN bang_diem_lop b ON b.id_bang_diem = k.id_bang_diem
                JOIN lop_hoc_phan lh ON lh.id_lop_hoc_phan = b.id_lop_hoc_phan
                JOIN hoc_ky hk ON hk.id_hoc_ky = lh.id_hoc_ky
                JOIN hoc_phan hp ON hp.id_hoc_phan = lh.id_hoc_phan
                LEFT JOIN tai_khoan tcb ON tcb.id_tai_khoan = b.id_nguoi_cong_bo
                WHERE sv.id_tai_khoan = ? AND b.trang_thai = 'DA_CONG_BO'
                  AND b.phien_ban = (
                      SELECT MAX(b2.phien_ban) FROM bang_diem_lop b2
                      WHERE b2.id_lop_hoc_phan = b.id_lop_hoc_phan AND b2.trang_thai = 'DA_CONG_BO'
                  )
                ORDER BY b.thoi_gian_cong_bo DESC, b.id_bang_diem DESC
                """, r -> new StudentPublishedGrade(
                    r.getLong(1), r.getInt(2), r.getLong(3), r.getString(4),
                    r.getString(5), r.getString(6), r.getString(7), r.getString(8), r.getInt(9),
                    parseComponents(r.getString(10)), parseScores(r.getString(11)),
                    r.getBigDecimal(12), r.getString(13), toDateTime(r.getTimestamp(14)), r.getString(15)),
                    studentAccountId);
        }
    }

    @Override
    public StatisticsReport getStatistics(long actorAccountId, String actorRole,
                                          Long semesterId, Long classId, BigDecimal passThreshold)
            throws SQLException, BusinessException {
        requireStaffOrTeacher(actorRole);
        Long teacherScope = isTeacherOnly(actorRole) ? actorAccountId : null;
        List<CourseClass> classes = courseClassStore.list(semesterId, null, null, null, null, teacherScope);
        if (classId != null && classId > 0) classes = classes.stream().filter(c -> c.id() == classId).toList();

        List<ClassStatistics> classStats = new ArrayList<>();
        Map<Long, List<BigDecimal>> scoresBySemester = new LinkedHashMap<>();
        Map<Long, int[]> countsBySemester = new LinkedHashMap<>();
        Map<Long, CourseClassStore.Semester> semesterMeta = new LinkedHashMap<>();

        try (var c = open()) {
            for (CourseClass cc : classes) {
                List<Enrollment> activeRoster = classRosterStore.listActiveRegistrations(cc.id());
                int totalStudents = activeRoster.size();

                Long pubSheetId = null;
                Integer pubVersion = null;
                LocalDateTime pubAt = null;
                try (var p = stmt(c, """
                    SELECT id_bang_diem, phien_ban, thoi_gian_cong_bo
                    FROM bang_diem_lop
                    WHERE id_lop_hoc_phan = ? AND trang_thai = 'DA_CONG_BO'
                    ORDER BY phien_ban DESC LIMIT 1
                    """, cc.id()); var r = p.executeQuery()) {
                    if (r.next()) {
                        pubSheetId = r.getLong(1);
                        pubVersion = r.getInt(2);
                        pubAt = toDateTime(r.getTimestamp(3));
                    }
                }
                Map<Long, BigDecimal> scoreByStudent = new HashMap<>();
                if (pubSheetId != null) {
                    try (var p = stmt(c, """
                        SELECT id_sinh_vien, diem_tong_ket FROM ket_qua_hoc_phan
                        WHERE id_bang_diem = ? AND diem_tong_ket IS NOT NULL
                        """, pubSheetId); var r = p.executeQuery()) {
                        while (r.next()) scoreByStudent.put(r.getLong(1), r.getBigDecimal(2));
                    }
                }
                List<BigDecimal> matchedScores = new ArrayList<>();
                for (Enrollment e : activeRoster) {
                    BigDecimal s = scoreByStudent.get(e.studentId());
                    if (s != null) matchedScores.add(s);
                }
                ScoreDistribution dist = GradeApprovalCalculations.summarizeScores(matchedScores, passThreshold);
                int ungradedCount = totalStudents - dist.gradedCount();

                classStats.add(new ClassStatistics(
                        cc.id(), cc.code(), cc.semester().id(), cc.semester().code(), cc.semester().name(),
                        cc.course().code(), cc.course().name(), cc.teacher() == null ? "Chưa phân công" : cc.teacher().fullName(),
                        pubSheetId, pubVersion, pubAt, totalStudents, dist.gradedCount(), ungradedCount,
                        dist.averageScore(), dist.minScore(), dist.maxScore(),
                        dist.excellentCount(), dist.goodCount(), dist.averageCount(), dist.weakCount(), dist.poorCount(),
                        passThreshold, dist.passedCount(), dist.failedCount(), dist.passRate()));

                long semId = cc.semester().id();
                semesterMeta.putIfAbsent(semId, cc.semester());
                int[] agg = countsBySemester.computeIfAbsent(semId, k -> new int[5]);
                agg[0] += 1;
                if (pubSheetId != null) agg[1] += 1;
                agg[2] += totalStudents;
                agg[3] += dist.gradedCount();
                agg[4] += ungradedCount;
                scoresBySemester.computeIfAbsent(semId, k -> new ArrayList<>()).addAll(matchedScores);
            }
        }
        List<SemesterStatistics> semStats = new ArrayList<>();
        for (var entry : semesterMeta.entrySet()) {
            long semId = entry.getKey();
            CourseClassStore.Semester sem = entry.getValue();
            int[] agg = countsBySemester.get(semId);
            ScoreDistribution dist = GradeApprovalCalculations.summarizeScores(scoresBySemester.get(semId), passThreshold);
            semStats.add(new SemesterStatistics(semId, sem.code(), sem.name(),
                    agg[0], agg[1], agg[2], agg[3], agg[4],
                    dist.averageScore(), passThreshold, dist.passedCount(), dist.failedCount(), dist.passRate()));
        }
        return new StatisticsReport(passThreshold, List.copyOf(semStats), List.copyOf(classStats));
    }

    private GradeSheetDetail fetchDetail(Connection c, long sheetId) throws SQLException, BusinessException {
        List<GradeSheetSummary> summaries = query(c, """
            SELECT b.id_bang_diem, lh.id_lop_hoc_phan, lh.ma_lop, hk.id_hoc_ky, hk.ma_hoc_ky, hk.ten_hoc_ky,
                   hp.id_hoc_phan, hp.ma_hoc_phan, hp.ten_hoc_phan, hp.so_tin_chi,
                   lh.id_giang_vien, COALESCE(gv.ho_ten, 'Chưa phân công'),
                   b.phien_ban, b.trang_thai,
                   b.id_nguoi_gui, tgui.ho_ten, b.thoi_gian_gui,
                   b.id_nguoi_duyet, COALESCE(tduyet.ho_ten, ''), b.thoi_gian_duyet,
                   b.id_nguoi_cong_bo, COALESCE(tcb.ho_ten, ''), b.thoi_gian_cong_bo,
                   b.ly_do_tra_lai, b.ghi_chu,
                   (SELECT COUNT(*) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem) AS student_cnt,
                   (SELECT COUNT(*) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem AND k.diem_tong_ket IS NOT NULL) AS graded_cnt,
                   (SELECT ROUND(AVG(k.diem_tong_ket), 2) FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem AND k.diem_tong_ket IS NOT NULL) AS avg_score
            FROM bang_diem_lop b
            JOIN lop_hoc_phan lh ON lh.id_lop_hoc_phan = b.id_lop_hoc_phan
            JOIN hoc_ky hk ON hk.id_hoc_ky = lh.id_hoc_ky
            JOIN hoc_phan hp ON hp.id_hoc_phan = lh.id_hoc_phan
            LEFT JOIN tai_khoan gv ON gv.id_tai_khoan = lh.id_giang_vien
            JOIN tai_khoan tgui ON tgui.id_tai_khoan = b.id_nguoi_gui
            LEFT JOIN tai_khoan tduyet ON tduyet.id_tai_khoan = b.id_nguoi_duyet
            LEFT JOIN tai_khoan tcb ON tcb.id_tai_khoan = b.id_nguoi_cong_bo
            WHERE b.id_bang_diem = ?
            """, MysqlGradeApprovalStore::mapSummary, sheetId);
        if (summaries.isEmpty()) throw new BusinessException("Không tìm thấy bảng điểm #" + sheetId + ".");
        String componentsRaw = query(c, "SELECT co_cau_diem FROM bang_diem_lop WHERE id_bang_diem=?",
                r -> r.getString(1), sheetId).get(0);
        List<GradeComponent> components = parseComponents(componentsRaw);
        List<StudentResultRow> rows = query(c, """
            SELECT k.id_ket_qua_hp, k.id_dang_ky, k.id_sinh_vien, sv.ma_sinh_vien, t.ho_ten,
                   k.diem_thanh_phan, k.diem_tong_ket, k.nhan_xet
            FROM ket_qua_hoc_phan k
            JOIN sinh_vien sv ON sv.id_sinh_vien = k.id_sinh_vien
            JOIN tai_khoan t ON t.id_tai_khoan = sv.id_tai_khoan
            WHERE k.id_bang_diem = ?
            ORDER BY sv.ma_sinh_vien ASC
            """, r -> new StudentResultRow(r.getLong(1), r.getLong(2), r.getLong(3), r.getString(4), r.getString(5),
                parseScores(r.getString(6)), r.getBigDecimal(7), r.getString(8)), sheetId);
        List<GradeHistoryEntry> hist = query(c, """
            SELECT l.id_lich_su_bd, l.id_bang_diem, l.id_lop_hoc_phan, l.phien_ban,
                   l.id_nguoi_thao_tac, t.ho_ten, l.hanh_dong, l.trang_thai_cu, l.trang_thai_moi,
                   l.ly_do, l.thoi_gian
            FROM lich_su_bang_diem l
            JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_thao_tac
            WHERE l.id_bang_diem = ?
            ORDER BY l.thoi_gian ASC, l.id_lich_su_bd ASC
            """, MysqlGradeApprovalStore::mapHistory, sheetId);
        return new GradeSheetDetail(summaries.get(0), components, rows, hist);
    }

    private static GradeSheetSummary mapSummary(ResultSet r) throws SQLException {
        return new GradeSheetSummary(
                r.getLong(1), r.getLong(2), r.getString(3), r.getLong(4), r.getString(5), r.getString(6),
                r.getLong(7), r.getString(8), r.getString(9), r.getInt(10),
                nullableLong(r, 11), r.getString(12), r.getInt(13), r.getString(14),
                r.getInt(26), r.getInt(27), r.getBigDecimal(28),
                r.getLong(15), r.getString(16), toDateTime(r.getTimestamp(17)),
                nullableLong(r, 18), r.getString(19), toDateTime(r.getTimestamp(20)),
                nullableLong(r, 21), r.getString(22), toDateTime(r.getTimestamp(23)),
                r.getString(24), r.getString(25));
    }

    private static GradeHistoryEntry mapHistory(ResultSet r) throws SQLException {
        return new GradeHistoryEntry(r.getLong(1), r.getLong(2), r.getLong(3), r.getInt(4),
                r.getLong(5), r.getString(6), r.getString(7), r.getString(8), r.getString(9),
                r.getString(10), toDateTime(r.getTimestamp(11)));
    }

    private static void writeHistory(Connection c, long sheetId, long classId, int version, long actorId,
                                     String action, String oldStatus, String newStatus, String reason) throws SQLException {
        try (var p = stmt(c, """
            INSERT INTO lich_su_bang_diem
              (id_bang_diem, id_lop_hoc_phan, phien_ban, id_nguoi_thao_tac, hanh_dong, trang_thai_cu, trang_thai_moi, ly_do, thoi_gian)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
            """, sheetId, classId, version, actorId, action, oldStatus, newStatus, reason == null ? "" : reason)) {
            p.executeUpdate();
        }
    }

    private static String toJson(Object value) throws BusinessException {
        try { return JSON.writeValueAsString(value); }
        catch (Exception e) { throw new BusinessException("Không thể tuần tự hóa dữ liệu JSON."); }
    }

    private static List<GradeComponent> parseComponents(String raw) {
        try { return raw == null ? List.of() : JSON.readValue(raw, COMPONENTS_TYPE); }
        catch (Exception e) { return List.of(); }
    }

    private static List<BigDecimal> parseScores(String raw) {
        try { return raw == null ? List.of() : JSON.readValue(raw, SCORES_TYPE); }
        catch (Exception e) { return List.of(); }
    }

    private static Long nullableLong(ResultSet r, int col) throws SQLException {
        long v = r.getLong(col);
        return r.wasNull() ? null : v;
    }

    private static LocalDateTime toDateTime(Timestamp ts) { return ts == null ? null : ts.toLocalDateTime(); }

    private static void requireAcademicOffice(String role) throws BusinessException {
        if (!"NHAN_VIEN_DAO_TAO".equals(role) && !"PHO_PHONG_DAO_TAO".equals(role)) {
            throw new BusinessException("Chỉ Phòng Đào tạo mới được duyệt, trả lại hoặc công bố bảng điểm.");
        }
    }

    private static void requireStaffOrTeacher(String role) throws BusinessException {
        if (!Set.of("NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIANG_VIEN_HUONG_DAN",
                "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "BAN_GIAM_HIEU", "QUAN_TRI").contains(role)) {
            throw new BusinessException("Vai trò hiện tại không có quyền xem quản lý bảng điểm.");
        }
    }

    private static boolean isTeacherOnly(String role) { return "GIANG_VIEN_HUONG_DAN".equals(role); }
}
