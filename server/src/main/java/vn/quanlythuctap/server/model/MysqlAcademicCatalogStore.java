package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class MysqlAcademicCatalogStore implements AcademicCatalogStore {
    @FunctionalInterface
    private interface Mapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private final String url;
    private final String user;
    private final String password;

    public MysqlAcademicCatalogStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection open() throws SQLException {
        return DbMonitor.connect(url, user, password, "AcademicCatalog");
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
    public List<Semester> listSemesters() throws SQLException {
        return query("SELECT id_hoc_ky,ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai "
                + "FROM hoc_ky ORDER BY id_hoc_ky", MysqlAcademicCatalogStore::semester);
    }

    @Override
    public Semester findSemester(long id) throws SQLException {
        return query("SELECT id_hoc_ky,ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai "
                + "FROM hoc_ky WHERE id_hoc_ky=?", MysqlAcademicCatalogStore::semester, id).stream()
                .findFirst().orElse(null);
    }

    @Override
    public Semester createSemester(SemesterDraft draft) throws SQLException, ConflictException {
        try (var connection = open(); var statement = connection.prepareStatement("""
                INSERT INTO hoc_ky(ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai)
                VALUES(?,?,?,?,?,'HOAT_DONG')
                """, Statement.RETURN_GENERATED_KEYS)) {
            bindSemester(statement, draft);
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã học kỳ đã tồn tại.");
                throw e;
            }
            return findSemester(generatedId(statement));
        }
    }

    @Override
    public Semester updateSemester(long id, SemesterDraft draft)
            throws SQLException, BusinessException, ConflictException {
        if (findSemester(id) == null) throw new BusinessException("Không tìm thấy học kỳ.");
        try (var connection = open(); var statement = connection.prepareStatement("""
                UPDATE hoc_ky SET ma_hoc_ky=?,ten_hoc_ky=?,nam_hoc=?,ngay_bat_dau=?,ngay_ket_thuc=?
                WHERE id_hoc_ky=?
                """)) {
            bindSemester(statement, draft);
            statement.setLong(6, id);
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã học kỳ đã tồn tại.");
                throw e;
            }
        }
        return findSemester(id);
    }

    @Override
    public Semester changeSemesterStatus(long id, String status) throws SQLException, BusinessException {
        if (status.equals("NGUNG_HOAT_DONG")) requireNoActiveClasses("id_hoc_ky", id, "học kỳ");
        setStatus("hoc_ky", "id_hoc_ky", id, status, "học kỳ");
        return findSemester(id);
    }

    @Override
    public List<Course> listCourses() throws SQLException {
        return query(courseSelect() + " ORDER BY hp.id_hoc_phan", MysqlAcademicCatalogStore::course);
    }

    @Override
    public Course findCourse(long id) throws SQLException {
        return query(courseSelect() + " WHERE hp.id_hoc_phan=?", MysqlAcademicCatalogStore::course, id).stream()
                .findFirst().orElse(null);
    }

    @Override
    public Course createCourse(CourseDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireActiveFaculty(draft.facultyId());
        try (var connection = open(); var statement = connection.prepareStatement("""
                INSERT INTO hoc_phan(ma_hoc_phan,ten_hoc_phan,so_tin_chi,id_khoa,trang_thai)
                VALUES(?,?,?,?, 'HOAT_DONG')
                """, Statement.RETURN_GENERATED_KEYS)) {
            bindCourse(statement, draft);
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã học phần đã tồn tại.");
                throw e;
            }
            return findCourse(generatedId(statement));
        }
    }

    @Override
    public Course updateCourse(long id, CourseDraft draft)
            throws SQLException, BusinessException, ConflictException {
        if (findCourse(id) == null) throw new BusinessException("Không tìm thấy học phần.");
        requireActiveFaculty(draft.facultyId());
        try (var connection = open(); var statement = connection.prepareStatement("""
                UPDATE hoc_phan SET ma_hoc_phan=?,ten_hoc_phan=?,so_tin_chi=?,id_khoa=? WHERE id_hoc_phan=?
                """)) {
            bindCourse(statement, draft);
            statement.setLong(5, id);
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã học phần đã tồn tại.");
                throw e;
            }
        }
        return findCourse(id);
    }

    @Override
    public Course changeCourseStatus(long id, String status) throws SQLException, BusinessException {
        Course course = findCourse(id);
        if (course == null) throw new BusinessException("Không tìm thấy học phần.");
        if (status.equals("HOAT_DONG")) requireActiveFaculty(course.facultyId());
        if (status.equals("NGUNG_HOAT_DONG")) requireNoActiveClasses("id_hoc_phan", id, "học phần");
        setStatus("hoc_phan", "id_hoc_phan", id, status, "học phần");
        return findCourse(id);
    }

    @Override
    public List<Faculty> listFaculties() throws SQLException {
        return query(facultySelect() + " ORDER BY id_don_vi", MysqlAcademicCatalogStore::faculty);
    }

    @Override
    public Faculty findFaculty(long id) throws SQLException {
        return query(facultySelect() + " AND id_don_vi=?", MysqlAcademicCatalogStore::faculty, id).stream()
                .findFirst().orElse(null);
    }

    @Override
    public Faculty createFaculty(FacultyDraft draft) throws SQLException, ConflictException {
        try (var connection = open(); var statement = connection.prepareStatement("""
                INSERT INTO don_vi_nha_truong(ma_khoa,ten_don_vi,loai_don_vi,trang_thai)
                VALUES(?,?,'KHOA','HOAT_DONG')
                """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, draft.code());
            statement.setString(2, draft.name());
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã khoa đã tồn tại.");
                throw e;
            }
            return findFaculty(generatedId(statement));
        }
    }

    @Override
    public Faculty updateFaculty(long id, FacultyDraft draft)
            throws SQLException, BusinessException, ConflictException {
        if (findFaculty(id) == null) throw new BusinessException("Không tìm thấy khoa.");
        try (var connection = open(); var statement = connection.prepareStatement("""
                UPDATE don_vi_nha_truong SET ma_khoa=?,ten_don_vi=?
                WHERE id_don_vi=? AND loai_don_vi='KHOA'
                """)) {
            statement.setString(1, draft.code());
            statement.setString(2, draft.name());
            statement.setLong(3, id);
            try {
                statement.executeUpdate();
            } catch (SQLException e) {
                if (duplicate(e)) throw new ConflictException("Mã khoa đã tồn tại.");
                throw e;
            }
        }
        return findFaculty(id);
    }

    @Override
    public Faculty changeFacultyStatus(long id, String status) throws SQLException, BusinessException {
        Faculty faculty = findFaculty(id);
        if (faculty == null) throw new BusinessException("Không tìm thấy khoa.");
        if (status.equals("NGUNG_HOAT_DONG")) {
            try (var connection = open(); var statement = statement(connection, """
                    SELECT (SELECT COUNT(*) FROM hoc_phan WHERE id_khoa=? AND trang_thai='HOAT_DONG')
                         + (SELECT COUNT(*) FROM sinh_vien WHERE id_khoa=? AND trang_thai_hoc='DANG_HOC')
                         + (SELECT COUNT(*) FROM ke_hoach_va_dot_thuc_tap WHERE id_khoa=? AND trang_thai IN ('NHAP','CHO_PHE_DUYET','DA_PHE_DUYET','MO_DANG_KY'))
                    """, id,id,id); var row = statement.executeQuery()) {
                if (row.next() && row.getLong(1) > 0)
                    throw new BusinessException("Không thể ngừng khoa vì còn sinh viên, học phần hoặc đợt thực tập đang tham chiếu khoa này.");
            }
        }
        setStatus("don_vi_nha_truong", "id_don_vi", id, status, "khoa", " AND loai_don_vi='KHOA'");
        return findFaculty(id);
    }

    @Override public List<CampusUnit> listCampusUnits() throws SQLException {
        return query("SELECT id_don_vi,COALESCE(ma_khoa,CONCAT('DV',id_don_vi)),ten_don_vi,loai_don_vi,trang_thai "
                + "FROM don_vi_nha_truong ORDER BY loai_don_vi,ten_don_vi",
                r -> new CampusUnit(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5)));
    }

    @Override public CampusUnit createCampusUnit(CampusUnitDraft draft)
            throws SQLException, BusinessException, ConflictException {
        try (var c=open(); var p=c.prepareStatement("INSERT INTO don_vi_nha_truong(ma_khoa,ten_don_vi,loai_don_vi,trang_thai) VALUES(?,?,?,'HOAT_DONG')",Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1,draft.type().equals("KHOA")?draft.code():null);p.setString(2,draft.name());p.setString(3,draft.type());
            try { p.executeUpdate(); }
            catch(SQLException e) { if(duplicate(e)) throw new ConflictException("Mã khoa đã tồn tại."); throw e; }
            long id=generatedId(p);return campusUnit(id);
        }
    }

    @Override public CampusUnit updateCampusUnit(long id, CampusUnitDraft draft)
            throws SQLException, BusinessException, ConflictException {
        CampusUnit old=campusUnit(id);if(old==null)throw new BusinessException("Không tìm thấy đơn vị.");
        if(old.type().equals("KHOA")&&!draft.type().equals("KHOA")) {
            try(var c=open();var p=statement(c,"SELECT EXISTS(SELECT 1 FROM sinh_vien WHERE id_khoa=?) OR EXISTS(SELECT 1 FROM hoc_phan WHERE id_khoa=?)",id,id);var r=p.executeQuery()) {
                r.next();if(r.getBoolean(1))throw new BusinessException("Không đổi loại khoa đang được hồ sơ sinh viên hoặc học phần sử dụng.");
            }
        }
        try(var c=open();var p=statement(c,"UPDATE don_vi_nha_truong SET ma_khoa=?,ten_don_vi=?,loai_don_vi=? WHERE id_don_vi=?",draft.type().equals("KHOA")?draft.code():null,draft.name(),draft.type(),id)) {
            try { if(p.executeUpdate()!=1)throw new BusinessException("Không tìm thấy đơn vị."); }
            catch(SQLException e){if(duplicate(e))throw new ConflictException("Mã khoa đã tồn tại.");throw e;}
        }
        return campusUnit(id);
    }

    @Override public CampusUnit changeCampusUnitStatus(long id,String status)throws SQLException,BusinessException {
        CampusUnit old=campusUnit(id);if(old==null)throw new BusinessException("Không tìm thấy đơn vị.");
        if(old.type().equals("KHOA")) { Faculty f=changeFacultyStatus(id,status);return new CampusUnit(id,f.code(),f.name(),"KHOA",f.status()); }
        setStatus("don_vi_nha_truong","id_don_vi",id,status,"đơn vị");return campusUnit(id);
    }

    private CampusUnit campusUnit(long id)throws SQLException {
        return query("SELECT id_don_vi,COALESCE(ma_khoa,CONCAT('DV',id_don_vi)),ten_don_vi,loai_don_vi,trang_thai FROM don_vi_nha_truong WHERE id_don_vi=?",
                r->new CampusUnit(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5)),id).stream().findFirst().orElse(null);
    }

    private void requireActiveFaculty(long id) throws SQLException, BusinessException {
        try (var connection = open(); var statement = statement(connection, """
                SELECT 1 FROM don_vi_nha_truong WHERE id_don_vi=? AND loai_don_vi='KHOA'
                  AND trang_thai='HOAT_DONG'
                """, id); var row = statement.executeQuery()) {
            if (!row.next()) throw new BusinessException("Khoa không tồn tại hoặc đã ngừng hoạt động.");
        }
    }

    private void requireNoActiveClasses(String referenceColumn, long id, String label)
            throws SQLException, BusinessException {
        try (var connection = open(); var statement = statement(connection,
                "SELECT COUNT(*) FROM lop_hoc_phan WHERE " + referenceColumn + "=? AND trang_thai='HOAT_DONG'", id);
             var row = statement.executeQuery()) {
            if (row.next() && row.getLong(1) > 0)
                throw new BusinessException("Không thể ngừng " + label + " vì vẫn còn lớp học phần đang hoạt động.");
        }
    }

    private void setStatus(String table, String key, long id, String status, String label)
            throws SQLException, BusinessException {
        setStatus(table, key, id, status, label, "");
    }

    private void setStatus(String table, String key, long id, String status, String label, String suffix)
            throws SQLException, BusinessException {
        try (var connection = open(); var statement = connection.prepareStatement(
                "UPDATE " + table + " SET trang_thai=? WHERE " + key + "=?" + suffix)) {
            statement.setString(1, status);
            statement.setLong(2, id);
            if (statement.executeUpdate() == 0) throw new BusinessException("Không tìm thấy " + label + ".");
        }
    }

    private static String courseSelect() {
        return """
                SELECT hp.id_hoc_phan,hp.ma_hoc_phan,hp.ten_hoc_phan,hp.so_tin_chi,hp.id_khoa,dv.ten_don_vi,
                       hp.trang_thai
                FROM hoc_phan hp JOIN don_vi_nha_truong dv ON dv.id_don_vi=hp.id_khoa
                """;
    }

    private static String facultySelect() {
        return "SELECT id_don_vi,ma_khoa,ten_don_vi,trang_thai FROM don_vi_nha_truong WHERE loai_don_vi='KHOA'";
    }

    private static Semester semester(ResultSet row) throws SQLException {
        return new Semester(row.getLong(1), row.getString(2), row.getString(3), row.getString(4),
                row.getObject(5, LocalDate.class), row.getObject(6, LocalDate.class), row.getString(7));
    }

    private static Course course(ResultSet row) throws SQLException {
        return new Course(row.getLong(1), row.getString(2), row.getString(3), row.getInt(4),
                row.getLong(5), row.getString(6), row.getString(7));
    }

    private static Faculty faculty(ResultSet row) throws SQLException {
        return new Faculty(row.getLong(1), row.getString(2), row.getString(3), row.getString(4));
    }

    private static void bindSemester(PreparedStatement statement, SemesterDraft draft) throws SQLException {
        statement.setString(1, draft.code());
        statement.setString(2, draft.name());
        statement.setString(3, draft.schoolYear());
        statement.setObject(4, draft.startDate());
        statement.setObject(5, draft.endDate());
    }

    private static void bindCourse(PreparedStatement statement, CourseDraft draft) throws SQLException {
        statement.setString(1, draft.code());
        statement.setString(2, draft.name());
        if (draft.credits() == null) statement.setNull(3, Types.INTEGER);
        else statement.setInt(3, draft.credits());
        statement.setLong(4, draft.facultyId());
    }

    private static long generatedId(PreparedStatement statement) throws SQLException {
        try (var keys = statement.getGeneratedKeys()) {
            if (!keys.next()) throw new SQLException("Không đọc được mã bản ghi vừa tạo.");
            return keys.getLong(1);
        }
    }

    private static boolean duplicate(SQLException error) {
        return error instanceof SQLIntegrityConstraintViolationException || error.getErrorCode() == 1062;
    }
}
