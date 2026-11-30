package vn.quanlythuctap.modules.hocvu;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HocVuStore {
    private static final Set<String> UNIT_TYPES =
        Set.of("KHOA", "PHONG_DAO_TAO", "PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU", "KHAC");
    private static final Set<String> UNIT_STATUSES = Set.of("HOAT_DONG", "NGUNG_HOAT_DONG");
    private static final Set<String> ACCOUNT_STATUSES = Set.of("HOAT_DONG", "BI_KHOA");
    private static final Set<String> STUDENT_STATUSES =
        Set.of("DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP");
    private static final Set<String> ROLES = Set.of(
        "SINH_VIEN", "GIAO_VU", "PHO_KHOA", "TRUONG_KHOA", "NHAN_VIEN_DAO_TAO",
        "PHO_PHONG_DAO_TAO", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV", "HANH_CHINH",
        "BAN_GIAM_HIEU", "GIANG_VIEN_HUONG_DAN", "DON_VI_THUC_TAP", "NGUOI_TIEP_NHAN",
        "NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "QUAN_TRI"
    );

    private final Map<Long, SchoolUnit> schoolUnits = new LinkedHashMap<>();
    private final Map<Long, InternshipUnit> internshipUnits = new LinkedHashMap<>();
    private final Map<Long, Account> accounts = new LinkedHashMap<>();
    private final Map<Long, ScopedRole> scopedRoles = new LinkedHashMap<>();
    private final Map<Long, Student> students = new LinkedHashMap<>();
    private long nextSchoolUnitId = 1;
    private long nextInternshipUnitId = 1;
    private long nextAccountId = 1;
    private long nextRoleId = 1;
    private long nextStudentId = 1;

    public record SchoolUnit(long id, String name, String type, String status) {}
    public record InternshipUnit(long id, String name, String address, String representative,
                                 String phone, String status) {}
    public record Account(long id, String username, String fullName, String email, String status) {}
    public record ScopedRole(long id, long accountId, Long schoolUnitId, Long internshipUnitId,
                             String role, LocalDate validFrom, LocalDate validTo) {}
    public record Student(long id, long accountId, long facultyId, String studentCode, String className,
                          String major, LocalDate birthDate, String status) {}
    public record SchoolUnitInput(String name, String type, String status) {}
    public record InternshipUnitInput(String name, String address, String representative,
                                      String phone, String status) {}
    public record AccountInput(String username, String fullName, String email, String status) {}
    public record ScopedRoleInput(long accountId, Long schoolUnitId, Long internshipUnitId,
                                  String role, LocalDate validFrom, LocalDate validTo) {}
    public record StudentInput(long accountId, long facultyId, String studentCode, String className,
                               String major, LocalDate birthDate, String status) {}

    public synchronized List<SchoolUnit> schoolUnits() {
        return List.copyOf(schoolUnits.values());
    }

    public synchronized SchoolUnit saveSchoolUnit(Long id, SchoolUnitInput input) {
        if (input == null) invalid("Thiếu thông tin đơn vị.");
        required(input.name(), "Tên đơn vị");
        maxLength(input.name(), 200, "Tên đơn vị");
        requireOneOf(input.type(), UNIT_TYPES, "Loại đơn vị");
        requireOneOf(input.status(), UNIT_STATUSES, "Trạng thái");
        SchoolUnit unit = new SchoolUnit(id == null ? nextSchoolUnitId++ : existing(id, schoolUnits, "đơn vị").id(),
            input.name().trim(), input.type(), input.status());
        schoolUnits.put(unit.id(), unit);
        return unit;
    }

    public synchronized void deleteSchoolUnit(long id) {
        existing(id, schoolUnits, "đơn vị");
        if (students.values().stream().anyMatch(student -> student.facultyId() == id)
            || scopedRoles.values().stream().anyMatch(role -> role.schoolUnitId() != null && role.schoolUnitId() == id)) {
            conflict("Không thể xóa đơn vị đang được sinh viên hoặc vai trò sử dụng.");
        }
        schoolUnits.remove(id);
    }

    public synchronized List<InternshipUnit> internshipUnits() {
        return List.copyOf(internshipUnits.values());
    }

    public synchronized InternshipUnit saveInternshipUnit(Long id, InternshipUnitInput input) {
        if (input == null) invalid("Thiếu thông tin đơn vị thực tập.");
        required(input.name(), "Tên đơn vị");
        required(input.address(), "Địa chỉ");
        required(input.representative(), "Người đại diện");
        required(input.phone(), "Điện thoại");
        maxLength(input.name(), 200, "Tên đơn vị");
        maxLength(input.address(), 300, "Địa chỉ");
        maxLength(input.representative(), 150, "Người đại diện");
        maxLength(input.phone(), 20, "Điện thoại");
        requireOneOf(input.status(), UNIT_STATUSES, "Trạng thái");
        InternshipUnit unit = new InternshipUnit(id == null ? nextInternshipUnitId++ :
            existing(id, internshipUnits, "đơn vị thực tập").id(), input.name().trim(), input.address().trim(),
            input.representative().trim(), input.phone().trim(), input.status());
        internshipUnits.put(unit.id(), unit);
        return unit;
    }

    public synchronized void deleteInternshipUnit(long id) {
        existing(id, internshipUnits, "đơn vị thực tập");
        if (scopedRoles.values().stream().anyMatch(role ->
            role.internshipUnitId() != null && role.internshipUnitId() == id)) {
            conflict("Không thể xóa đơn vị thực tập đang được vai trò sử dụng.");
        }
        internshipUnits.remove(id);
    }

    public synchronized List<Account> accounts() {
        return List.copyOf(accounts.values());
    }

    public synchronized Account saveAccount(Long id, AccountInput input) {
        if (input == null) invalid("Thiếu thông tin tài khoản.");
        required(input.username(), "Tên đăng nhập");
        required(input.fullName(), "Họ tên");
        required(input.email(), "Email");
        maxLength(input.username(), 100, "Tên đăng nhập");
        maxLength(input.fullName(), 150, "Họ tên");
        maxLength(input.email(), 200, "Email");
        if (!input.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) invalid("Email không hợp lệ.");
        requireOneOf(input.status(), ACCOUNT_STATUSES, "Trạng thái tài khoản");
        String username = input.username().trim();
        if (accounts.values().stream().anyMatch(account -> account.username().equalsIgnoreCase(username)
            && (id == null || account.id() != id))) {
            conflict("Tên đăng nhập đã tồn tại.");
        }
        Account account = new Account(id == null ? nextAccountId++ : existing(id, accounts, "tài khoản").id(),
            username, input.fullName().trim(), input.email().trim(), input.status());
        accounts.put(account.id(), account);
        return account;
    }

    public synchronized void deleteAccount(long id) {
        existing(id, accounts, "tài khoản");
        if (students.values().stream().anyMatch(student -> student.accountId() == id)
            || scopedRoles.values().stream().anyMatch(role -> role.accountId() == id)) {
            conflict("Không thể xóa tài khoản đang được sinh viên hoặc vai trò sử dụng.");
        }
        accounts.remove(id);
    }

    public synchronized List<ScopedRole> scopedRoles() {
        return List.copyOf(scopedRoles.values());
    }

    public synchronized ScopedRole saveScopedRole(Long id, ScopedRoleInput input) {
        if (input == null) invalid("Thiếu thông tin vai trò.");
        existing(input.accountId(), accounts, "tài khoản");
        if ((input.schoolUnitId() == null) == (input.internshipUnitId() == null)) {
            invalid("Vai trò phải thuộc đúng một đơn vị nhà trường hoặc đơn vị thực tập.");
        }
        if (input.schoolUnitId() != null) existing(input.schoolUnitId(), schoolUnits, "đơn vị nhà trường");
        if (input.internshipUnitId() != null) {
            existing(input.internshipUnitId(), internshipUnits, "đơn vị thực tập");
        }
        requireOneOf(input.role(), ROLES, "Vai trò");
        if (input.validFrom() == null || (input.validTo() != null && input.validTo().isBefore(input.validFrom()))) {
            invalid("Khoảng hiệu lực không hợp lệ.");
        }
        ScopedRole role = new ScopedRole(id == null ? nextRoleId++ :
            existing(id, scopedRoles, "vai trò").id(), input.accountId(), input.schoolUnitId(),
            input.internshipUnitId(), input.role(), input.validFrom(), input.validTo());
        scopedRoles.put(role.id(), role);
        return role;
    }

    public synchronized void deleteScopedRole(long id) {
        existing(id, scopedRoles, "vai trò");
        scopedRoles.remove(id);
    }

    public synchronized List<Student> students() {
        return List.copyOf(students.values());
    }

    public synchronized Student saveStudent(Long id, StudentInput input) {
        if (input == null) invalid("Thiếu thông tin sinh viên.");
        existing(input.accountId(), accounts, "tài khoản");
        SchoolUnit faculty = existing(input.facultyId(), schoolUnits, "khoa");
        if (!faculty.type().equals("KHOA")) invalid("Đơn vị của sinh viên phải có loại KHOA.");
        required(input.studentCode(), "Mã sinh viên");
        required(input.className(), "Lớp");
        required(input.major(), "Ngành");
        if (input.birthDate() == null) invalid("Ngày sinh là bắt buộc.");
        if (input.birthDate().isAfter(LocalDate.now())) invalid("Ngày sinh không thể ở tương lai.");
        maxLength(input.studentCode(), 30, "Mã sinh viên");
        maxLength(input.className(), 50, "Lớp");
        maxLength(input.major(), 100, "Ngành");
        requireOneOf(input.status(), STUDENT_STATUSES, "Trạng thái học");
        String code = input.studentCode().trim();
        if (students.values().stream().anyMatch(student -> student.studentCode().equalsIgnoreCase(code)
            && (id == null || student.id() != id))) {
            conflict("Mã sinh viên đã tồn tại.");
        }
        if (students.values().stream().anyMatch(student -> student.accountId() == input.accountId()
            && (id == null || student.id() != id))) {
            conflict("Tài khoản này đã được gán cho một sinh viên.");
        }
        Student student = new Student(id == null ? nextStudentId++ :
            existing(id, students, "sinh viên").id(), input.accountId(), input.facultyId(), code,
            input.className().trim(), input.major().trim(), input.birthDate(), input.status());
        students.put(student.id(), student);
        return student;
    }

    public synchronized void deleteStudent(long id) {
        existing(id, students, "sinh viên");
        students.remove(id);
    }

    private static <T> T existing(long id, Map<Long, T> values, String label) {
        T value = values.get(id);
        if (value == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, label + " không tồn tại.");
        return value;
    }

    private static void required(String value, String label) {
        if (value == null || value.isBlank()) invalid(label + " là bắt buộc.");
    }

    private static void maxLength(String value, int max, String label) {
        if (value.length() > max) invalid(label + " vượt quá " + max + " ký tự.");
    }

    private static void requireOneOf(String value, Set<String> allowed, String label) {
        if (value == null || !allowed.contains(value)) invalid(label + " không hợp lệ.");
    }

    private static void invalid(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static void conflict(String message) {
        throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
