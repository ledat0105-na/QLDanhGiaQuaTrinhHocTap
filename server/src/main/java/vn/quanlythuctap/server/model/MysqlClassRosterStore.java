package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public final class MysqlClassRosterStore implements ClassRosterStore {
    private record Student(long id, String code, String studyStatus, String accountStatus) {}
    private record ClassReference(long semesterId, long courseId, String status) {}

    private final String url;
    private final String user;
    private final String password;

    public MysqlClassRosterStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection open() throws SQLException {
        return DbMonitor.connect(url, user, password, "ClassRoster");
    }

    private static PreparedStatement statement(Connection connection, String sql, Object... args)
            throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            return statement;
        } catch (SQLException e) {
            statement.close();
            throw e;
        }
    }

    @Override
    public List<Enrollment> list(long classId, boolean includeWithdrawn) throws SQLException {
        String sql = """
                SELECT dk.id_dang_ky,sv.id_sinh_vien,sv.ma_sinh_vien,t.ho_ten,sv.lop,sv.nganh,dk.trang_thai
                FROM dang_ky_lop_hoc_phan dk
                JOIN sinh_vien sv ON sv.id_sinh_vien=dk.id_sinh_vien
                JOIN tai_khoan t ON t.id_tai_khoan=sv.id_tai_khoan
                WHERE dk.id_lop_hoc_phan=?
                """ + (includeWithdrawn ? "" : " AND dk.trang_thai='DANG_HOC' ")
                + " ORDER BY sv.ma_sinh_vien,dk.id_dang_ky";
        try (var connection = open(); var query = statement(connection, sql, classId);
             var rows = query.executeQuery()) {
            List<Enrollment> result = new ArrayList<>();
            while (rows.next()) result.add(enrollment(rows));
            return result;
        }
    }

    @Override
    public List<Enrollment> listActiveRegistrations(long classId) throws SQLException {
        return list(classId, false);
    }

    @Override
    public List<Enrollment> addStudents(long classId, List<String> studentCodes)
            throws SQLException, BusinessException, ConflictException {
        validateCodes(studentCodes);
        try (var connection = open()) {
            connection.setAutoCommit(false);
            try {
                ClassReference classReference = lockActiveClass(connection, classId);
                var students = new ArrayList<Student>();
                // Lock student rows in stable order so concurrent requests cannot bypass duplicate checks.
                for (String code : studentCodes.stream().map(String::trim)
                        .sorted(String.CASE_INSENSITIVE_ORDER).toList()) {
                    Student student = lockStudentByCode(connection, code);
                    validateStudent(student);
                    students.add(student);
                }
                for (Student student : students) {
                    Enrollment existing = findEnrollment(connection, classId, student.id());
                    if (existing != null && existing.status().equals("DANG_HOC"))
                        throw duplicateInClass(student.code());
                    ensureNoCourseConflict(connection, classReference, student, classId);
                }
                for (Student student : students) {
                    Enrollment existing = findEnrollment(connection, classId, student.id());
                    if (existing == null) insertEnrollment(connection, classId, student);
                    else updateStatus(connection, existing.registrationId(), "DANG_HOC");
                }
                connection.commit();
            } catch (SQLException | BusinessException | ConflictException e) {
                connection.rollback();
                throw e;
            }
        }
        return list(classId, false);
    }

    @Override
    public Enrollment changeStatus(long classId, long studentId, String status)
            throws SQLException, BusinessException, ConflictException {
        if (!status.equals("DANG_HOC") && !status.equals("DA_RUT"))
            throw new BusinessException("Trạng thái đăng ký chỉ được là DANG_HOC hoặc DA_RUT.");
        long registrationId;
        try (var connection = open()) {
            connection.setAutoCommit(false);
            try {
                ClassReference classReference = lockActiveClass(connection, classId);
                Student student = lockStudentById(connection, studentId);
                Enrollment existing = findEnrollment(connection, classId, studentId);
                if (existing == null) throw new BusinessException("Sinh viên chưa có đăng ký trong lớp.");
                if (status.equals("DANG_HOC")) {
                    validateStudent(student);
                    ensureNoCourseConflict(connection, classReference, student, classId);
                }
                registrationId = existing.registrationId();
                // Keep the registration row so future grades remain attached to the same student enrollment.
                if (!existing.status().equals(status)) updateStatus(connection, registrationId, status);
                connection.commit();
            } catch (SQLException | BusinessException | ConflictException e) {
                connection.rollback();
                throw e;
            }
        }
        return findEnrollment(classId, registrationId);
    }

    private static ClassReference lockActiveClass(Connection connection, long classId)
            throws SQLException, BusinessException {
        try (var query = statement(connection, """
                SELECT id_hoc_ky,id_hoc_phan,trang_thai
                FROM lop_hoc_phan WHERE id_lop_hoc_phan=? FOR UPDATE
                """, classId); var row = query.executeQuery()) {
            if (!row.next()) throw new BusinessException("Không tìm thấy lớp học phần.");
            ClassReference found = new ClassReference(row.getLong(1), row.getLong(2), row.getString(3));
            if (!found.status().equals("HOAT_DONG"))
                throw new BusinessException("Không thể thêm hoặc rút sinh viên vì lớp đã đóng.");
            return found;
        }
    }

    private static Student lockStudentByCode(Connection connection, String code)
            throws SQLException, BusinessException {
        try (var query = statement(connection, """
                SELECT sv.id_sinh_vien,sv.ma_sinh_vien,sv.trang_thai_hoc,t.trang_thai
                FROM sinh_vien sv LEFT JOIN tai_khoan t ON t.id_tai_khoan=sv.id_tai_khoan
                WHERE UPPER(sv.ma_sinh_vien)=? FOR UPDATE
                """, code.toUpperCase(Locale.ROOT)); var row = query.executeQuery()) {
            if (!row.next()) throw new BusinessException("Không tìm thấy sinh viên có mã " + code + ".");
            return new Student(row.getLong(1), row.getString(2), row.getString(3), row.getString(4));
        }
    }

    private static Student lockStudentById(Connection connection, long studentId)
            throws SQLException, BusinessException {
        try (var query = statement(connection, """
                SELECT sv.id_sinh_vien,sv.ma_sinh_vien,sv.trang_thai_hoc,t.trang_thai
                FROM sinh_vien sv LEFT JOIN tai_khoan t ON t.id_tai_khoan=sv.id_tai_khoan
                WHERE sv.id_sinh_vien=? FOR UPDATE
                """, studentId); var row = query.executeQuery()) {
            if (!row.next()) throw new BusinessException("Không tìm thấy sinh viên.");
            return new Student(row.getLong(1), row.getString(2), row.getString(3), row.getString(4));
        }
    }

    private static Enrollment findEnrollment(Connection connection, long classId, long studentId)
            throws SQLException {
        String sql = """
                SELECT dk.id_dang_ky,sv.id_sinh_vien,sv.ma_sinh_vien,t.ho_ten,sv.lop,sv.nganh,dk.trang_thai
                FROM dang_ky_lop_hoc_phan dk
                JOIN sinh_vien sv ON sv.id_sinh_vien=dk.id_sinh_vien
                JOIN tai_khoan t ON t.id_tai_khoan=sv.id_tai_khoan
                WHERE dk.id_lop_hoc_phan=? AND dk.id_sinh_vien=? FOR UPDATE
                """;
        try (var query = statement(connection, sql, classId, studentId); var row = query.executeQuery()) {
            return row.next() ? enrollment(row) : null;
        }
    }

    private static void ensureNoCourseConflict(Connection connection, ClassReference target, Student student,
                                               long targetClassId)
            throws SQLException, ConflictException {
        try (var query = statement(connection, """
                SELECT other.id_lop_hoc_phan
                FROM dang_ky_lop_hoc_phan dk
                JOIN lop_hoc_phan other ON other.id_lop_hoc_phan=dk.id_lop_hoc_phan
                WHERE dk.id_sinh_vien=? AND dk.trang_thai='DANG_HOC'
                  AND other.id_lop_hoc_phan<>? AND other.id_hoc_ky=? AND other.id_hoc_phan=?
                LIMIT 1 FOR UPDATE
                """, student.id(), targetClassId, target.semesterId(), target.courseId());
             var row = query.executeQuery()) {
            if (row.next()) throw duplicateCourseSemester(student.code());
        }
    }

    private static void insertEnrollment(Connection connection, long classId, Student student)
            throws SQLException, ConflictException {
        try (var query = statement(connection, """
                INSERT INTO dang_ky_lop_hoc_phan(id_lop_hoc_phan,id_sinh_vien,trang_thai,ngay_them)
                VALUES(?,?,'DANG_HOC',CURRENT_DATE)
                """, classId, student.id())) {
            try {
                query.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw duplicateInClass(student.code());
                throw e;
            }
        }
    }

    private static void updateStatus(Connection connection, long registrationId, String status) throws SQLException {
        try (var query = statement(connection,
                "UPDATE dang_ky_lop_hoc_phan SET trang_thai=? WHERE id_dang_ky=?", status, registrationId)) {
            query.executeUpdate();
        }
    }

    private Enrollment findEnrollment(long classId, long registrationId) throws SQLException {
        try (var connection = open(); var query = statement(connection, """
                SELECT dk.id_dang_ky,sv.id_sinh_vien,sv.ma_sinh_vien,t.ho_ten,sv.lop,sv.nganh,dk.trang_thai
                FROM dang_ky_lop_hoc_phan dk
                JOIN sinh_vien sv ON sv.id_sinh_vien=dk.id_sinh_vien
                JOIN tai_khoan t ON t.id_tai_khoan=sv.id_tai_khoan
                WHERE dk.id_lop_hoc_phan=? AND dk.id_dang_ky=?
                """, classId, registrationId); var row = query.executeQuery()) {
            if (!row.next()) throw new SQLException("Không đọc được thông tin đăng ký vừa cập nhật.");
            return enrollment(row);
        }
    }

    private static Enrollment enrollment(ResultSet row) throws SQLException {
        return new Enrollment(row.getLong(1), row.getLong(2), row.getString(3), row.getString(4),
                row.getString(5), row.getString(6), row.getString(7));
    }

    private static void validateCodes(List<String> codes) throws BusinessException {
        if (codes == null || codes.isEmpty())
            throw new BusinessException("Danh sách mã sinh viên không được để trống.");
        var unique = new HashSet<String>();
        for (String code : codes) {
            if (code == null || code.isBlank()) throw new BusinessException("Mã sinh viên không được để trống.");
            if (!unique.add(code.trim().toUpperCase(Locale.ROOT)))
                throw new BusinessException("Danh sách có mã sinh viên bị lặp: " + code.trim() + ".");
        }
    }

    private static void validateStudent(Student student) throws BusinessException {
        if (!"DANG_HOC".equals(student.studyStatus()))
            throw new BusinessException("Sinh viên " + student.code() + " không ở trạng thái đang học.");
        if (!"HOAT_DONG".equals(student.accountStatus()))
            throw new BusinessException("Tài khoản của sinh viên " + student.code() + " đã ngừng hoạt động.");
    }

    private static ConflictException duplicateInClass(String code) {
        return new ConflictException("Sinh viên " + code + " đã có đăng ký đang học trong lớp này.");
    }

    private static ConflictException duplicateCourseSemester(String code) {
        return new ConflictException("Sinh viên " + code
                + " đang học học phần này trong cùng học kỳ ở lớp khác.");
    }

    private static boolean duplicate(SQLException error) {
        return error.getErrorCode() == 1062;
    }
}
