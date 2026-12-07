package vn.quanlythuctap.server.model;

import java.sql.Connection;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Organisation;
import vn.quanlythuctap.server.model.WorkflowStore.AccountDraft;
import vn.quanlythuctap.server.model.WorkflowStore.DepartmentSummary;
import vn.quanlythuctap.server.model.WorkflowStore.ManagedAccount;
import vn.quanlythuctap.server.model.WorkflowStore.ManagedOrganisation;
import vn.quanlythuctap.server.model.WorkflowStore.OrganisationDraft;
import vn.quanlythuctap.server.model.WorkflowStore.StudentDraft;
import vn.quanlythuctap.server.model.WorkflowStore.StudentProfile;

/**
 * Bounded context DAO cho danh mục tài khoản, hồ sơ sinh viên, khoa và đơn vị thực tập.
 * Tách từ {@link MysqlStore}, giữ nguyên toàn bộ quy tắc nghiệp vụ và SQL giao dịch.
 */
final class MysqlAccountStudentOrgDao {
    private final MysqlStore parent;

    MysqlAccountStudentOrgDao(MysqlStore parent) {
        this.parent = parent;
    }

    Organisation[] organisations() throws SQLException {
        return parent.query("""
            SELECT id_don_vi_tt,ten_don_vi FROM don_vi_thuc_tap
            WHERE trang_thai='HOAT_DONG' ORDER BY ten_don_vi LIMIT 500
            """, r -> new Organisation(r.getLong(1), r.getString(2))).toArray(Organisation[]::new);
    }

    List<ManagedOrganisation> listManagedOrganisations() throws SQLException {
        return parent.query("SELECT id_don_vi_tt,ten_don_vi,dia_chi,nguoi_dai_dien,dien_thoai,trang_thai FROM don_vi_thuc_tap ORDER BY id_don_vi_tt DESC LIMIT 2000",
                r -> new ManagedOrganisation(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6)));
    }

    ManagedOrganisation createManagedOrganisation(OrganisationDraft draft) throws SQLException, ConflictException {
        long id;
        try (var c = parent.open();
             var p = c.prepareStatement("INSERT INTO don_vi_thuc_tap(ten_don_vi,dia_chi,nguoi_dai_dien,dien_thoai,trang_thai) VALUES(?,?,?,?, 'HOAT_DONG')", Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, draft.name());
            p.setString(2, draft.address());
            p.setString(3, draft.representative());
            p.setString(4, draft.phone());
            p.executeUpdate();
            try (var keys = p.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không lấy được mã đơn vị thực tập.");
                id = keys.getLong(1);
            }
        }
        return findManagedOrganisation(id);
    }

    ManagedOrganisation updateManagedOrganisation(long id, OrganisationDraft draft)
            throws SQLException, BusinessException, ConflictException {
        try (var c = parent.open();
             var p = MysqlStore.statement(c, "UPDATE don_vi_thuc_tap SET ten_don_vi=?,dia_chi=?,nguoi_dai_dien=?,dien_thoai=? WHERE id_don_vi_tt=?",
                     draft.name(), draft.address(), draft.representative(), draft.phone(), id)) {
            if (p.executeUpdate() != 1) throw new BusinessException("Không tìm thấy đơn vị thực tập.");
        }
        return findManagedOrganisation(id);
    }

    ManagedOrganisation changeManagedOrganisationStatus(long id, String status) throws SQLException, BusinessException {
        try (var c = parent.open();
             var p = MysqlStore.statement(c, "UPDATE don_vi_thuc_tap SET trang_thai=? WHERE id_don_vi_tt=?", status, id)) {
            if (p.executeUpdate() != 1) throw new BusinessException("Không tìm thấy đơn vị thực tập.");
        }
        return findManagedOrganisation(id);
    }

    private ManagedOrganisation findManagedOrganisation(long id) throws SQLException {
        return parent.query("SELECT id_don_vi_tt,ten_don_vi,dia_chi,nguoi_dai_dien,dien_thoai,trang_thai FROM don_vi_thuc_tap WHERE id_don_vi_tt=?",
                r -> new ManagedOrganisation(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6)), id)
                .stream().findFirst().orElse(null);
    }

    List<DepartmentSummary> listDepartments() throws SQLException {
        return parent.query("""
            SELECT id_don_vi,ten_don_vi FROM don_vi_nha_truong
            WHERE loai_don_vi='KHOA' AND trang_thai='HOAT_DONG' ORDER BY ten_don_vi
            """, r -> new DepartmentSummary(r.getLong(1), r.getString(2)));
    }

    List<ManagedAccount> listManagedAccounts() throws SQLException {
        return parent.query("""
            SELECT t.id_tai_khoan,t.ten_dang_nhap,t.ho_ten,t.email,t.ma_vai_tro,t.trang_thai,
              (SELECT v.id_don_vi FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan
                AND v.ma_vai_tro=t.ma_vai_tro AND v.hieu_luc_tu<=CURRENT_DATE
                AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
                ORDER BY v.id_phan_quyen DESC LIMIT 1),
              (SELECT v.id_don_vi_tt FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan
                AND v.ma_vai_tro=t.ma_vai_tro AND v.hieu_luc_tu<=CURRENT_DATE
                AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
                ORDER BY v.id_phan_quyen DESC LIMIT 1)
            FROM tai_khoan t ORDER BY t.id_tai_khoan DESC LIMIT 2000
            """, r -> new ManagedAccount(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), MysqlStore.nullableLong(r, 7), MysqlStore.nullableLong(r, 8)));
    }

    ManagedAccount createManagedAccount(AccountDraft draft) throws SQLException, BusinessException, ConflictException {
        String hash = Passwords.encode(draft.password().toCharArray());
        try (var c = parent.open()) {
            c.setAutoCommit(false);
            try {
                long id;
                try (var p = c.prepareStatement("INSERT INTO tai_khoan(ten_dang_nhap,mat_khau_bam,ma_vai_tro,ho_ten,email,trang_thai) VALUES(?,?,?,?,?,'HOAT_DONG')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    p.setString(1, draft.username());
                    p.setString(2, hash);
                    p.setString(3, draft.role());
                    p.setString(4, draft.fullName());
                    p.setString(5, draft.email());
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không lấy được mã tài khoản vừa tạo.");
                        id = keys.getLong(1);
                    }
                }
                insertRoleScope(c, id, draft.role(), draft.facultyId(), draft.internshipUnitId());
                c.commit();
            } catch (SQLException | BusinessException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sql && MysqlStore.duplicate(sql)) {
                    throw new ConflictException("Tên đăng nhập đã tồn tại hoặc phạm vi không hợp lệ.");
                }
                throw e;
            }
        }
        return findManagedAccountByUsername(draft.username()).orElseThrow();
    }

    ManagedAccount updateManagedAccount(long id, AccountDraft draft)
            throws SQLException, BusinessException, ConflictException {
        try (var c = parent.open()) {
            c.setAutoCommit(false);
            try {
                boolean hasStudent;
                try (var p = MysqlStore.statement(c, "SELECT EXISTS(SELECT 1 FROM sinh_vien WHERE id_tai_khoan=?)", id);
                     var r = p.executeQuery()) {
                    r.next();
                    hasStudent = r.getBoolean(1);
                }
                try (var p = MysqlStore.statement(c, "SELECT ma_vai_tro,trang_thai FROM tai_khoan WHERE id_tai_khoan=? FOR UPDATE", id);
                     var r = p.executeQuery()) {
                    if (!r.next()) throw new BusinessException("Không tìm thấy tài khoản.");
                    boolean removingAdmin = r.getString(1).equals("QUAN_TRI") && (!draft.role().equals("QUAN_TRI") || !draft.status().equals("HOAT_DONG"));
                    if (removingAdmin) {
                        try (var count = MysqlStore.statement(c, "SELECT COUNT(*) FROM tai_khoan WHERE ma_vai_tro='QUAN_TRI' AND trang_thai='HOAT_DONG' AND id_tai_khoan<>?", id);
                             var n = count.executeQuery()) {
                            n.next();
                            if (n.getLong(1) == 0) {
                                throw new BusinessException("Không thể hạ quyền hoặc khóa quản trị viên cuối cùng đang hoạt động.");
                            }
                        }
                    }
                }
                if (hasStudent && !draft.role().equals("SINH_VIEN")) {
                    throw new BusinessException("Tài khoản đang gắn với hồ sơ sinh viên nên không thể đổi sang vai trò khác.");
                }
                String sql = draft.password() == null || draft.password().isBlank()
                        ? "UPDATE tai_khoan SET ho_ten=?,email=?,ma_vai_tro=?,trang_thai=? WHERE id_tai_khoan=?"
                        : "UPDATE tai_khoan SET ho_ten=?,email=?,ma_vai_tro=?,trang_thai=?,mat_khau_bam=? WHERE id_tai_khoan=?";
                try (var p = c.prepareStatement(sql)) {
                    p.setString(1, draft.fullName());
                    p.setString(2, draft.email());
                    p.setString(3, draft.role());
                    p.setString(4, draft.status());
                    if (draft.password() == null || draft.password().isBlank()) p.setLong(5, id);
                    else {
                        p.setString(5, Passwords.encode(draft.password().toCharArray()));
                        p.setLong(6, id);
                    }
                    if (p.executeUpdate() != 1) throw new BusinessException("Không tìm thấy tài khoản.");
                }
                try (var p = MysqlStore.statement(c, "DELETE FROM vai_tro_theo_pham_vi WHERE id_tai_khoan=? AND hieu_luc_tu>=CURRENT_DATE", id)) {
                    p.executeUpdate();
                }
                try (var p = MysqlStore.statement(c, "UPDATE vai_tro_theo_pham_vi SET hieu_luc_den=DATE_SUB(CURRENT_DATE,INTERVAL 1 DAY) WHERE id_tai_khoan=? AND hieu_luc_tu<CURRENT_DATE AND (hieu_luc_den IS NULL OR hieu_luc_den>=CURRENT_DATE)", id)) {
                    p.executeUpdate();
                }
                insertRoleScope(c, id, draft.role(), draft.facultyId(), draft.internshipUnitId());
                c.commit();
            } catch (SQLException | BusinessException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sqlError && MysqlStore.duplicate(sqlError)) {
                    throw new ConflictException("Không cập nhật được tài khoản do dữ liệu trùng hoặc phạm vi không hợp lệ.");
                }
                throw e;
            }
        }
        return findManagedAccount(id);
    }

    void resetPassword(long accountId, String passwordHash) throws SQLException, BusinessException {
        try (var c = parent.open();
             var p = MysqlStore.statement(c, "UPDATE tai_khoan SET mat_khau_bam=? WHERE id_tai_khoan=? AND trang_thai='HOAT_DONG'",
                     passwordHash, accountId)) {
            if (p.executeUpdate() == 0) {
                throw new BusinessException("Không tìm thấy tài khoản đang hoạt động.");
            }
        }
    }

    List<StudentProfile> listStudentProfiles(String search, Long facultyId) throws SQLException {
        String query = search == null ? "" : search.trim();
        String sql = """
            SELECT s.id_sinh_vien,s.id_tai_khoan,t.ten_dang_nhap,t.ho_ten,t.email,s.ma_sinh_vien,
                   s.id_khoa,d.ten_don_vi,s.lop,s.nganh,s.ngay_sinh,s.trang_thai_hoc,t.trang_thai
            FROM sinh_vien s JOIN tai_khoan t ON t.id_tai_khoan=s.id_tai_khoan
            JOIN don_vi_nha_truong d ON d.id_don_vi=s.id_khoa WHERE 1=1
            """ + (facultyId == null ? "" : " AND s.id_khoa=?")
                + (query.isBlank() ? "" : " AND (t.ho_ten LIKE ? OR s.ma_sinh_vien LIKE ? OR s.lop LIKE ? OR s.nganh LIKE ? OR t.ten_dang_nhap LIKE ?)")
                + " ORDER BY s.ma_sinh_vien LIMIT 2000";
        var args = new ArrayList<Object>();
        if (facultyId != null) args.add(facultyId);
        if (!query.isBlank()) {
            String pattern = "%" + query + "%";
            for (int i = 0; i < 5; i++) args.add(pattern);
        }
        return parent.query(sql, r -> new StudentProfile(r.getLong(1), r.getLong(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), r.getLong(7), r.getString(8), r.getString(9), r.getString(10),
                r.getDate(11).toLocalDate(), r.getString(12), r.getString(13)), args.toArray());
    }

    StudentProfile createStudentProfile(StudentDraft draft) throws SQLException, BusinessException, ConflictException {
        long id;
        try (var c = parent.open()) {
            c.setAutoCommit(false);
            try {
                long accountId;
                try (var p = c.prepareStatement("INSERT INTO tai_khoan(ten_dang_nhap,mat_khau_bam,ma_vai_tro,ho_ten,email,trang_thai) VALUES(?,?, 'SINH_VIEN',?,?, 'HOAT_DONG')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    p.setString(1, draft.username());
                    p.setString(2, Passwords.encode(draft.password().toCharArray()));
                    p.setString(3, draft.fullName());
                    p.setString(4, draft.email());
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không lấy được mã tài khoản sinh viên.");
                        accountId = keys.getLong(1);
                    }
                }
                try (var p = c.prepareStatement("INSERT INTO sinh_vien(id_tai_khoan,id_khoa,ma_sinh_vien,lop,nganh,ngay_sinh,trang_thai_hoc) VALUES(?,?,?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    p.setLong(1, accountId);
                    p.setLong(2, draft.facultyId());
                    p.setString(3, draft.studentCode());
                    p.setString(4, draft.className());
                    p.setString(5, draft.major());
                    p.setDate(6, Date.valueOf(draft.birthDate()));
                    p.setString(7, draft.studyStatus());
                    p.executeUpdate();
                    try (var keys = p.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không lấy được mã hồ sơ sinh viên.");
                        id = keys.getLong(1);
                    }
                }
                insertRoleScope(c, accountId, "SINH_VIEN", draft.facultyId(), null);
                c.commit();
            } catch (SQLException | BusinessException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sql && MysqlStore.duplicate(sql)) {
                    throw new ConflictException("Tên đăng nhập hoặc mã sinh viên đã tồn tại; kiểm tra lại dữ liệu.");
                }
                throw e;
            }
        }
        return listStudentProfiles("", null).stream().filter(s -> s.id() == id).findFirst()
                .orElseThrow(() -> new SQLException("Không đọc được hồ sơ sinh viên vừa tạo."));
    }

    StudentProfile updateStudentProfile(long id, StudentDraft draft)
            throws SQLException, BusinessException, ConflictException {
        try (var c = parent.open()) {
            c.setAutoCommit(false);
            try {
                long accountId;
                try (var p = MysqlStore.statement(c, "SELECT id_tai_khoan FROM sinh_vien WHERE id_sinh_vien=? FOR UPDATE", id);
                     var r = p.executeQuery()) {
                    if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ sinh viên.");
                    accountId = r.getLong(1);
                }
                String accountSql = draft.password() == null || draft.password().isBlank()
                        ? "UPDATE tai_khoan SET ho_ten=?,email=? WHERE id_tai_khoan=?"
                        : "UPDATE tai_khoan SET ho_ten=?,email=?,mat_khau_bam=? WHERE id_tai_khoan=?";
                try (var p = c.prepareStatement(accountSql)) {
                    p.setString(1, draft.fullName());
                    p.setString(2, draft.email());
                    if (draft.password() == null || draft.password().isBlank()) p.setLong(3, accountId);
                    else {
                        p.setString(3, Passwords.encode(draft.password().toCharArray()));
                        p.setLong(4, accountId);
                    }
                    p.executeUpdate();
                }
                try (var p = MysqlStore.statement(c, "UPDATE sinh_vien SET id_khoa=?,ma_sinh_vien=?,lop=?,nganh=?,ngay_sinh=?,trang_thai_hoc=? WHERE id_sinh_vien=?",
                        draft.facultyId(), draft.studentCode(), draft.className(), draft.major(), Date.valueOf(draft.birthDate()), draft.studyStatus(), id)) {
                    if (p.executeUpdate() != 1) throw new BusinessException("Không tìm thấy hồ sơ sinh viên.");
                }
                try (var p = MysqlStore.statement(c, "UPDATE vai_tro_theo_pham_vi SET id_don_vi=? WHERE id_tai_khoan=? AND ma_vai_tro='SINH_VIEN' AND (hieu_luc_den IS NULL OR hieu_luc_den>=CURRENT_DATE)",
                        draft.facultyId(), accountId)) {
                    p.executeUpdate();
                }
                c.commit();
            } catch (SQLException | BusinessException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof SQLException sql && MysqlStore.duplicate(sql)) {
                    throw new ConflictException("Mã sinh viên đã được sử dụng.");
                }
                throw e;
            }
        }
        return listStudentProfiles("", null).stream().filter(s -> s.id() == id).findFirst()
                .orElseThrow(() -> new BusinessException("Không tìm thấy hồ sơ sinh viên."));
    }

    Optional<ManagedAccount> findManagedAccountByUsername(String username) throws SQLException {
        if (username == null || username.isBlank()) return Optional.empty();
        return parent.query("""
            SELECT t.id_tai_khoan,t.ten_dang_nhap,t.ho_ten,t.email,t.ma_vai_tro,t.trang_thai,
              (SELECT v.id_don_vi FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro=t.ma_vai_tro
                AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) ORDER BY v.id_phan_quyen DESC LIMIT 1),
              (SELECT v.id_don_vi_tt FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro=t.ma_vai_tro
                AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) ORDER BY v.id_phan_quyen DESC LIMIT 1)
            FROM tai_khoan t WHERE t.ten_dang_nhap=?
            """, r -> new ManagedAccount(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), MysqlStore.nullableLong(r, 7), MysqlStore.nullableLong(r, 8)), username)
                .stream().filter(a -> a.username().equals(username)).findFirst();
    }

    private void insertRoleScope(Connection c, long accountId, String role, Long facultyId, Long internshipUnitId)
            throws SQLException, BusinessException {
        try (var p = MysqlStore.statement(c, "INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan,id_don_vi,id_don_vi_tt,ma_vai_tro,hieu_luc_tu,hieu_luc_den) VALUES(?,?,?,?,CURRENT_DATE,NULL)",
                accountId, facultyId, internshipUnitId, role)) {
            p.executeUpdate();
        }
    }

    private ManagedAccount findManagedAccount(long id) throws SQLException {
        return parent.query("""
            SELECT t.id_tai_khoan,t.ten_dang_nhap,t.ho_ten,t.email,t.ma_vai_tro,t.trang_thai,
              (SELECT v.id_don_vi FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro=t.ma_vai_tro
                AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) ORDER BY v.id_phan_quyen DESC LIMIT 1),
              (SELECT v.id_don_vi_tt FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro=t.ma_vai_tro
                AND v.hieu_luc_tu<=CURRENT_DATE AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE) ORDER BY v.id_phan_quyen DESC LIMIT 1)
            FROM tai_khoan t WHERE t.id_tai_khoan=?
            """, r -> new ManagedAccount(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), MysqlStore.nullableLong(r, 7), MysqlStore.nullableLong(r, 8)), id)
                .stream().findFirst().orElse(null);
    }
}
