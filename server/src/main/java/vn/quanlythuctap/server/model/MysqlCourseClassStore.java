package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public final class MysqlCourseClassStore implements CourseClassStore {
    @FunctionalInterface
    private interface Mapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private final String url;
    private final String user;
    private final String password;

    public MysqlCourseClassStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection open() throws SQLException {
        return DbMonitor.connect(url, user, password, "CourseClass");
    }

    private static PreparedStatement statement(Connection connection, String sql, Object... args) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement;
        } catch (SQLException e) {
            statement.close();
            throw e;
        }
    }

    private <T> List<T> query(String sql, Mapper<T> mapper, Object... args) throws SQLException {
        var result = new ArrayList<T>();
        try (var connection = open(); var statement = statement(connection, sql, args);
             var rows = statement.executeQuery()) {
            while (rows.next()) result.add(mapper.map(rows));
        }
        return result;
    }

    @Override
    public List<CourseClass> list(Long semesterId, Long courseId, Long facultyId, Long teacherId,
                                  String query, Long assignedTeacherId) throws SQLException {
        var sql = new StringBuilder(select()).append(" WHERE 1=1");
        var params = new ArrayList<Object>();
        if (semesterId != null) {
            sql.append(" AND hk.id_hoc_ky=?");
            params.add(semesterId);
        }
        if (courseId != null) {
            sql.append(" AND hp.id_hoc_phan=?");
            params.add(courseId);
        }
        if (facultyId != null) {
            sql.append(" AND dv.id_don_vi=?");
            params.add(facultyId);
        }
        if (assignedTeacherId != null) {
            sql.append(" AND lh.id_giang_vien=?");
            params.add(assignedTeacherId);
        } else if (teacherId != null) {
            sql.append(" AND lh.id_giang_vien=?");
            params.add(teacherId);
        }
        if (query != null && !query.isBlank()) {
            sql.append(" AND (LOWER(lh.ma_lop) LIKE ? OR LOWER(hp.ten_hoc_phan) LIKE ?)");
            String pattern = "%" + query.trim().toLowerCase(java.util.Locale.ROOT) + "%";
            params.add(pattern);
            params.add(pattern);
        }
        sql.append(" ORDER BY lh.id_lop_hoc_phan");
        return query(sql.toString(), MysqlCourseClassStore::courseClass, params.toArray());
    }

    @Override
    public CourseClass find(long id) throws SQLException {
        return query(select() + " WHERE lh.id_lop_hoc_phan=?", MysqlCourseClassStore::courseClass, id)
                .stream().findFirst().orElse(null);
    }

    @Override
    public List<Teacher> listTeachers() throws SQLException {
        return query("""
                SELECT DISTINCT t.id_tai_khoan,t.ho_ten
                FROM tai_khoan t JOIN vai_tro_theo_pham_vi v ON v.id_tai_khoan=t.id_tai_khoan
                WHERE t.trang_thai='HOAT_DONG' AND v.ma_vai_tro='GIANG_VIEN_HUONG_DAN'
                  AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
                ORDER BY t.ho_ten,t.id_tai_khoan
                """, row -> new Teacher(row.getLong(1), row.getString(2)));
    }

    @Override
    public CourseClass create(Draft draft) throws SQLException, BusinessException, ConflictException {
        long id;
        try (var connection = open()) {
            validateReferences(connection, draft.semesterId(), draft.courseId());
            try (var statement = connection.prepareStatement("""
                    INSERT INTO lop_hoc_phan(ma_lop,id_hoc_ky,id_hoc_phan,trang_thai)
                    VALUES(?,?,?,'HOAT_DONG')
                    """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, draft.code());
                statement.setLong(2, draft.semesterId());
                statement.setLong(3, draft.courseId());
                try {
                    statement.executeUpdate();
                } catch (SQLException e) {
                    if (duplicate(e)) throw new ConflictException("Mã lớp đã tồn tại.");
                    throw e;
                }
                try (var keys = statement.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không đọc được mã lớp vừa tạo.");
                    id = keys.getLong(1);
                }
            }
        }
        return find(id);
    }

    @Override
    public CourseClass update(long id, Draft draft)
            throws SQLException, BusinessException, ConflictException {
        try (var connection = open()) {
            if (!exists(connection, id)) throw new BusinessException("Không tìm thấy lớp học phần.");
            validateReferences(connection, draft.semesterId(), draft.courseId());
            try (var statement = statement(connection, """
                    UPDATE lop_hoc_phan SET ma_lop=?,id_hoc_ky=?,id_hoc_phan=? WHERE id_lop_hoc_phan=?
                    """, draft.code(), draft.semesterId(), draft.courseId(), id)) {
                try {
                    statement.executeUpdate();
                } catch (SQLException e) {
                    if (duplicate(e)) throw new ConflictException("Mã lớp đã tồn tại.");
                    throw e;
                }
            }
        }
        return find(id);
    }

    @Override
    public CourseClass assignTeacher(long id, Long teacherId) throws SQLException, BusinessException {
        try (var connection = open()) {
            if (!exists(connection, id)) throw new BusinessException("Không tìm thấy lớp học phần.");
            if (teacherId != null) requireTeacher(connection, teacherId);
            try (var statement = statement(connection,
                    "UPDATE lop_hoc_phan SET id_giang_vien=? WHERE id_lop_hoc_phan=?", teacherId, id)) {
                statement.executeUpdate();
            }
        }
        return find(id);
    }

    @Override
    public CourseClass changeStatus(long id, String status) throws SQLException, BusinessException {
        try (var connection = open()) {
            Long semesterId;
            Long courseId;
            try (var statement = statement(connection,
                    "SELECT id_hoc_ky,id_hoc_phan FROM lop_hoc_phan WHERE id_lop_hoc_phan=?", id);
                 var row = statement.executeQuery()) {
                if (!row.next()) throw new BusinessException("Không tìm thấy lớp học phần.");
                semesterId = row.getLong(1);
                courseId = row.getLong(2);
            }
            if (status.equals("HOAT_DONG")) validateReferences(connection, semesterId, courseId);
            try (var statement = statement(connection,
                    "UPDATE lop_hoc_phan SET trang_thai=? WHERE id_lop_hoc_phan=?", status, id)) {
                statement.executeUpdate();
            }
        }
        return find(id);
    }

    private static boolean exists(Connection connection, long id) throws SQLException {
        try (var statement = statement(connection,
                "SELECT 1 FROM lop_hoc_phan WHERE id_lop_hoc_phan=?", id);
             var row = statement.executeQuery()) {
            return row.next();
        }
    }

    private static void validateReferences(Connection connection, Long semesterId, Long courseId)
            throws SQLException, BusinessException {
        try (var statement = statement(connection, """
                SELECT hk.trang_thai,hp.trang_thai,dv.trang_thai,dv.loai_don_vi
                FROM hoc_ky hk
                LEFT JOIN hoc_phan hp ON hp.id_hoc_phan=?
                LEFT JOIN don_vi_nha_truong dv ON dv.id_don_vi=hp.id_khoa
                WHERE hk.id_hoc_ky=?
                """, courseId, semesterId); var row = statement.executeQuery()) {
            if (!row.next()) throw new BusinessException("Học kỳ không tồn tại.");
            if (!"HOAT_DONG".equals(row.getString(1)))
                throw new BusinessException("Học kỳ đã ngừng hoạt động.");
            if (row.getString(2) == null) throw new BusinessException("Học phần không tồn tại.");
            if (!"HOAT_DONG".equals(row.getString(2)))
                throw new BusinessException("Học phần đã ngừng hoạt động.");
            if (!"KHOA".equals(row.getString(4)) || !"HOAT_DONG".equals(row.getString(3)))
                throw new BusinessException("Khoa của học phần không tồn tại hoặc đã ngừng hoạt động.");
        }
    }

    private static void requireTeacher(Connection connection, long id) throws SQLException, BusinessException {
        try (var statement = statement(connection, """
                SELECT 1 FROM tai_khoan t
                WHERE t.id_tai_khoan=? AND t.trang_thai='HOAT_DONG'
                  AND EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v
                    WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro='GIANG_VIEN_HUONG_DAN'
                      AND v.hieu_luc_tu<=CURRENT_DATE
                      AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE))
                """, id); var row = statement.executeQuery()) {
            if (!row.next()) throw new BusinessException(
                    "Tài khoản không tồn tại, đã ngừng hoạt động hoặc không có vai trò giảng viên hướng dẫn còn hiệu lực.");
        }
    }

    private static String select() {
        return """
                SELECT lh.id_lop_hoc_phan,lh.ma_lop,hk.id_hoc_ky,hk.ma_hoc_ky,hk.ten_hoc_ky,
                       hp.id_hoc_phan,hp.ma_hoc_phan,hp.ten_hoc_phan,hp.so_tin_chi,dv.id_don_vi,dv.ma_khoa,dv.ten_don_vi,
                       t.id_tai_khoan,t.ho_ten,lh.trang_thai,
                       (SELECT COUNT(*) FROM dang_ky_lop_hoc_phan dk
                       WHERE dk.id_lop_hoc_phan=lh.id_lop_hoc_phan AND dk.trang_thai='DANG_HOC') AS si_so
                       ,hk.nam_hoc
                FROM lop_hoc_phan lh
                JOIN hoc_ky hk ON hk.id_hoc_ky=lh.id_hoc_ky
                JOIN hoc_phan hp ON hp.id_hoc_phan=lh.id_hoc_phan
                JOIN don_vi_nha_truong dv ON dv.id_don_vi=hp.id_khoa
                LEFT JOIN tai_khoan t ON t.id_tai_khoan=lh.id_giang_vien
                """;
    }

    private static CourseClass courseClass(ResultSet row) throws SQLException {
        long teacherId = row.getLong(13);
        Teacher teacher = row.wasNull() ? null : new Teacher(teacherId, row.getString(14));
        return new CourseClass(row.getLong(1), row.getString(2),
                new Semester(row.getLong(3), row.getString(4), row.getString(5), row.getString(17)),
                new Course(row.getLong(6), row.getString(7), row.getString(8), row.getInt(9),
                        new Faculty(row.getLong(10), row.getString(11), row.getString(12))),
                teacher, row.getString(15), row.getLong(16));
    }

    private static boolean duplicate(SQLException error) {
        return error instanceof SQLIntegrityConstraintViolationException || error.getErrorCode() == 1062;
    }
}
