package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore.CourseDraft;
import vn.quanlythuctap.server.model.AcademicCatalogStore.FacultyDraft;
import vn.quanlythuctap.server.model.AcademicCatalogStore.SemesterDraft;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.model.CourseClassStore.Draft;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

/**
 * Socket handlers for AcademicCatalogWindow, CourseClassWindow, and ClassRosterWindow.
 * Reuses existing AcademicCatalogStore, CourseClassStore, and ClassRosterStore with exact REST RBAC and validation.
 */
final class AcademicSocketHandlers {
    private static final String TEACHER_ROLE = "GIANG_VIEN_HUONG_DAN";
    private static final Set<String> EDIT_ROLES = Set.of(
            "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI"
    );

    private final ObjectMapper json;
    private final AcademicCatalogStore catalogStore;
    private final CourseClassStore courseClassStore;
    private final ClassRosterStore classRosterStore;

    AcademicSocketHandlers(
            ObjectMapper json,
            AcademicCatalogStore catalogStore,
            CourseClassStore courseClassStore,
            ClassRosterStore classRosterStore
    ) {
        this.json = json;
        this.catalogStore = catalogStore;
        this.courseClassStore = courseClassStore;
        this.classRosterStore = classRosterStore;
    }

    Object handle(Session actor, String action, JsonNode payload)
            throws SQLException, BusinessException, ConflictException {
        return switch (action) {
            case "CATALOG_LIST" -> catalogList(payload);
            case "CATALOG_CREATE" -> { requireEditor(actor); yield catalogCreate(payload); }
            case "CATALOG_UPDATE" -> { requireEditor(actor); yield catalogUpdate(payload); }
            case "CATALOG_CHANGE_STATUS" -> { requireEditor(actor); yield catalogChangeStatus(payload); }
            case "COURSE_CLASS_LIST" -> courseClassList(actor, payload);
            case "TEACHER_LIST" -> { requireEditor(actor); yield requireCourseClasses().listTeachers(); }
            case "COURSE_CLASS_CREATE" -> { requireEditor(actor); yield courseClassCreate(payload); }
            case "COURSE_CLASS_UPDATE" -> { requireEditor(actor); yield courseClassUpdate(payload); }
            case "COURSE_CLASS_ASSIGN_TEACHER" -> { requireEditor(actor); yield courseClassAssignTeacher(payload); }
            case "COURSE_CLASS_CHANGE_STATUS" -> { requireEditor(actor); yield courseClassChangeStatus(payload); }
            case "CLASS_ROSTER_LIST" -> classRosterList(actor, payload);
            case "CLASS_ROSTER_ADD" -> { requireEditor(actor); yield classRosterAdd(payload); }
            case "CLASS_ROSTER_CHANGE_STATUS" -> { requireEditor(actor); yield classRosterChangeStatus(payload); }
            default -> throw new BusinessException("UNSUPPORTED_ACTION:" + action);
        };
    }

    private Object catalogList(JsonNode payload) throws SQLException, BusinessException {
        AcademicCatalogStore store = requireCatalog();
        String resource = reqText(payload, "resource", "Loại danh mục");
        return switch (resource) {
            case "hoc-ky" -> store.listSemesters();
            case "hoc-phan" -> store.listCourses();
            case "khoa" -> store.listFaculties();
            default -> throw new BusinessException("Danh mục không được hỗ trợ: " + resource);
        };
    }

    private Object catalogCreate(JsonNode payload) throws SQLException, BusinessException, ConflictException {
        AcademicCatalogStore store = requireCatalog();
        String resource = reqText(payload, "resource", "Loại danh mục");
        return switch (resource) {
            case "hoc-ky" -> store.createSemester(parseSemesterDraft(payload));
            case "hoc-phan" -> store.createCourse(parseCourseDraft(payload));
            case "khoa" -> store.createFaculty(parseFacultyDraft(payload));
            default -> throw new BusinessException("Danh mục không được hỗ trợ: " + resource);
        };
    }

    private Object catalogUpdate(JsonNode payload) throws SQLException, BusinessException, ConflictException {
        AcademicCatalogStore store = requireCatalog();
        String resource = reqText(payload, "resource", "Loại danh mục");
        long id = reqPositiveLong(payload, "id", "Mã bản ghi");
        return switch (resource) {
            case "hoc-ky" -> store.updateSemester(id, parseSemesterDraft(payload));
            case "hoc-phan" -> store.updateCourse(id, parseCourseDraft(payload));
            case "khoa" -> store.updateFaculty(id, parseFacultyDraft(payload));
            default -> throw new BusinessException("Danh mục không được hỗ trợ: " + resource);
        };
    }

    private Object catalogChangeStatus(JsonNode payload) throws SQLException, BusinessException {
        AcademicCatalogStore store = requireCatalog();
        String resource = reqText(payload, "resource", "Loại danh mục");
        long id = reqPositiveLong(payload, "id", "Mã bản ghi");
        String status = validateActiveStatus(reqText(payload, "status", "Trạng thái"));
        return switch (resource) {
            case "hoc-ky" -> store.changeSemesterStatus(id, status);
            case "hoc-phan" -> store.changeCourseStatus(id, status);
            case "khoa" -> store.changeFacultyStatus(id, status);
            default -> throw new BusinessException("Danh mục không được hỗ trợ: " + resource);
        };
    }

    private Object courseClassList(Session actor, JsonNode payload) throws SQLException, BusinessException {
        requireViewer(actor);
        CourseClassStore store = requireCourseClasses();
        Long hocKyId = optPositiveLong(payload, "hocKyId");
        Long hocPhanId = optPositiveLong(payload, "hocPhanId");
        Long khoaId = optPositiveLong(payload, "khoaId");
        Long giangVienId = optPositiveLong(payload, "giangVienId");
        String q = optText(payload, "q");
        Long assignedTeacherId = TEACHER_ROLE.equals(actor.role()) ? actor.accountId() : null;
        return store.list(hocKyId, hocPhanId, khoaId, giangVienId, q, assignedTeacherId);
    }

    private Object courseClassCreate(JsonNode payload) throws SQLException, BusinessException, ConflictException {
        return requireCourseClasses().create(parseCourseClassDraft(payload));
    }

    private Object courseClassUpdate(JsonNode payload) throws SQLException, BusinessException, ConflictException {
        long id = reqPositiveLong(payload, "id", "Mã lớp học phần");
        return requireCourseClasses().update(id, parseCourseClassDraft(payload));
    }

    private Object courseClassAssignTeacher(JsonNode payload) throws SQLException, BusinessException {
        long id = reqPositiveLong(payload, "id", "Mã lớp học phần");
        Long teacherId = optNullableLong(payload, "giangVienId");
        if (teacherId != null && teacherId <= 0) {
            throw new IllegalArgumentException("Mã tài khoản giảng viên phải là số dương hoặc null để bỏ gán.");
        }
        return requireCourseClasses().assignTeacher(id, teacherId);
    }

    private Object courseClassChangeStatus(JsonNode payload) throws SQLException, BusinessException {
        long id = reqPositiveLong(payload, "id", "Mã lớp học phần");
        String status = validateActiveStatus(reqText(payload, "status", "Trạng thái lớp học phần"));
        return requireCourseClasses().changeStatus(id, status);
    }

    private Object classRosterList(Session actor, JsonNode payload) throws SQLException, BusinessException {
        requireViewer(actor);
        long classId = reqPositiveLong(payload, "classId", "Mã lớp học phần");
        boolean includeDaRut = payload != null && payload.path("includeDaRut").asBoolean(false);
        if (includeDaRut) requireEditor(actor);
        requireAssignedClass(actor, classId);
        return requireClassRoster().list(classId, includeDaRut);
    }

    private Object classRosterAdd(JsonNode payload) throws SQLException, BusinessException, ConflictException {
        long classId = reqPositiveLong(payload, "classId", "Mã lớp học phần");
        requireClassExists(classId);
        JsonNode codesNode = payload == null ? null : payload.get("studentCodes");
        List<String> studentCodes = (codesNode == null || codesNode.isNull())
                ? List.of()
                : json.convertValue(codesNode, new TypeReference<List<String>>() {});
        return requireClassRoster().addStudents(classId, studentCodes);
    }

    private Object classRosterChangeStatus(JsonNode payload)
            throws SQLException, BusinessException, ConflictException {
        long classId = reqPositiveLong(payload, "classId", "Mã lớp học phần");
        long studentId = reqPositiveLong(payload, "studentId", "Mã sinh viên");
        requireClassExists(classId);
        String status = reqText(payload, "status", "Trạng thái đăng ký sinh viên");
        if (!"DANG_HOC".equals(status) && !"DA_RUT".equals(status)) {
            throw new IllegalArgumentException("Trạng thái đăng ký chỉ được là DANG_HOC hoặc DA_RUT.");
        }
        return requireClassRoster().changeStatus(classId, studentId, status);
    }

    private void requireAssignedClass(Session actor, long classId) throws SQLException, BusinessException {
        CourseClass cc = requireClassExists(classId);
        if (TEACHER_ROLE.equals(actor.role())
                && (cc.teacher() == null || cc.teacher().accountId() != actor.accountId())) {
            throw new BusinessException("Bạn không được xem danh sách sinh viên của lớp chưa được phân công.");
        }
    }

    private CourseClass requireClassExists(long classId) throws SQLException, BusinessException {
        CourseClass cc = requireCourseClasses().find(classId);
        if (cc == null) {
            throw new BusinessException("Không tìm thấy lớp học phần.");
        }
        return cc;
    }

    private static void requireViewer(Session actor) throws BusinessException {
        if (TEACHER_ROLE.equals(actor.role())) return;
        requireEditor(actor);
    }

    private static void requireEditor(Session actor) throws BusinessException {
        if (!EDIT_ROLES.contains(actor.role())) {
            throw new BusinessException("Vai trò hiện tại không được phép thực hiện thao tác này.");
        }
    }

    private static SemesterDraft parseSemesterDraft(JsonNode p) {
        String code = reqText(p, "code", "Mã học kỳ");
        String name = reqText(p, "name", "Tên học kỳ");
        String schoolYear = reqText(p, "schoolYear", "Năm học");
        String startRaw = reqText(p, "startDate", "Ngày bắt đầu");
        String endRaw = reqText(p, "endDate", "Ngày kết thúc");
        if (code.length() > 30 || name.length() > 200 || schoolYear.length() > 20) {
            throw new IllegalArgumentException("Mã học kỳ tối đa 30, tên tối đa 200 và năm học tối đa 20 ký tự.");
        }
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startRaw);
            end = LocalDate.parse(endRaw);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Ngày học kỳ phải đúng định dạng yyyy-MM-dd.");
        }
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("Ngày kết thúc học kỳ phải sau ngày bắt đầu.");
        }
        return new SemesterDraft(code, name, schoolYear, start, end);
    }

    private static CourseDraft parseCourseDraft(JsonNode p) {
        String code = reqText(p, "code", "Mã học phần");
        String name = reqText(p, "name", "Tên học phần");
        long facultyId = reqPositiveLong(p, "facultyId", "Khoa");
        if (code.length() > 30 || name.length() > 200) {
            throw new IllegalArgumentException("Mã học phần tối đa 30 và tên tối đa 200 ký tự.");
        }
        JsonNode creditsNode = p == null ? null : p.get("credits");
        if (creditsNode == null || creditsNode.isNull()) {
            throw new IllegalArgumentException("Thiếu số tín chỉ học phần.");
        }
        BigDecimal credits;
        try {
            credits = new BigDecimal(creditsNode.asText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Số tín chỉ phải là số nguyên dương.");
        }
        if (credits.signum() <= 0 || credits.stripTrailingZeros().scale() > 0
                || credits.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("Số tín chỉ phải là số nguyên dương trong phạm vi cho phép.");
        }
        return new CourseDraft(code, name, credits.intValueExact(), facultyId);
    }

    private static FacultyDraft parseFacultyDraft(JsonNode p) {
        String code = reqText(p, "code", "Mã khoa");
        String name = reqText(p, "name", "Tên khoa");
        if (code.length() > 30 || name.length() > 200) {
            throw new IllegalArgumentException("Mã khoa tối đa 30 và tên khoa tối đa 200 ký tự.");
        }
        return new FacultyDraft(code, name);
    }

    private static Draft parseCourseClassDraft(JsonNode p) {
        String code = reqText(p, "code", "Mã lớp");
        if (code.length() > 30) {
            throw new IllegalArgumentException("Mã lớp tối đa 30 ký tự.");
        }
        long hocKyId = reqPositiveLong(p, "hocKyId", "Học kỳ");
        long hocPhanId = reqPositiveLong(p, "hocPhanId", "Học phần");
        return new Draft(code, hocKyId, hocPhanId);
    }

    private static String validateActiveStatus(String status) {
        if (!"HOAT_DONG".equals(status) && !"NGUNG_HOAT_DONG".equals(status)) {
            throw new IllegalArgumentException("Trạng thái chỉ được là HOAT_DONG hoặc NGUNG_HOAT_DONG.");
        }
        return status;
    }

    private AcademicCatalogStore requireCatalog() throws BusinessException {
        if (catalogStore == null) throw new BusinessException("Dịch vụ Danh mục học vụ chưa được kích hoạt.");
        return catalogStore;
    }

    private CourseClassStore requireCourseClasses() throws BusinessException {
        if (courseClassStore == null) throw new BusinessException("Dịch vụ Lớp học phần chưa được kích hoạt.");
        return courseClassStore;
    }

    private ClassRosterStore requireClassRoster() throws BusinessException {
        if (classRosterStore == null) throw new BusinessException("Dịch vụ Sinh viên trong lớp chưa được kích hoạt.");
        return classRosterStore;
    }

    private static String reqText(JsonNode p, String field, String label) {
        String val = optText(p, field);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Thiếu " + label + ".");
        }
        return val.trim();
    }

    private static String optText(JsonNode p, String field) {
        if (p == null || !p.has(field) || p.get(field).isNull()) return null;
        return p.get(field).asText();
    }

    private static long reqPositiveLong(JsonNode p, String field, String label) {
        if (p == null || !p.has(field) || p.get(field).isNull()) {
            throw new IllegalArgumentException("Thiếu " + label + ".");
        }
        long v = p.get(field).asLong(0L);
        if (v <= 0) {
            throw new IllegalArgumentException(label + " phải là số dương.");
        }
        return v;
    }

    private static Long optPositiveLong(JsonNode p, String field) {
        if (p == null || !p.has(field) || p.get(field).isNull()) return null;
        long v = p.get(field).asLong(0L);
        return v > 0 ? v : null;
    }

    private static Long optNullableLong(JsonNode p, String field) {
        if (p == null || !p.has(field) || p.get(field).isNull()) return null;
        return p.get(field).asLong();
    }
}
