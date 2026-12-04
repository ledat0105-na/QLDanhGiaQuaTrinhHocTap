package vn.quanlythuctap.server.controller;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore.*;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api")
public final class AcademicCatalogController {
    public record StatusRequest(String status) {}
    public record CourseRequest(String code, String name, BigDecimal credits, long facultyId) {}
    private static final String[] EDIT_ROLES =
            {"NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI"};

    private final AcademicCatalogStore store;
    private final InternshipController sessions;

    public AcademicCatalogController(AcademicCatalogStore store, InternshipController sessions) {
        this.store = store;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/hoc-ky")
    public List<Semester> semesters(@SocketToken String token) throws SQLException {
        current(token);
        return store.listSemesters();
    }

    @SocketRoute(operation = "READ", value = "/hoc-ky/{id}")
    public Semester semester(@SocketToken String token, @SocketPath("id") long id) throws SQLException {
        current(token);
        Semester result = store.findSemester(id);
        if (result == null) throw missing("Không tìm thấy học kỳ.");
        return result;
    }

    @SocketRoute(operation = "CREATE", value = "/hoc-ky")
    public Semester createSemester(@SocketToken String token, @SocketBody SemesterDraft draft)
            throws SQLException, ConflictException {
        requireEditor(current(token));
        validateSemester(draft);
        return store.createSemester(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/hoc-ky/{id}")
    public Semester updateSemester(@SocketToken String token, @SocketPath("id") long id,
                                   @SocketBody SemesterDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateSemester(draft);
        return store.updateSemester(id, clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/hoc-ky/{id}/status")
    public Semester semesterStatus(@SocketToken String token, @SocketPath("id") long id,
                                   @SocketBody StatusRequest request) throws SQLException, BusinessException {
        requireEditor(current(token));
        return store.changeSemesterStatus(id, status(request));
    }

    @SocketRoute(operation = "READ", value = "/hoc-phan")
    public List<Course> courses(@SocketToken String token) throws SQLException {
        current(token);
        return store.listCourses();
    }

    @SocketRoute(operation = "READ", value = "/hoc-phan/{id}")
    public Course course(@SocketToken String token, @SocketPath("id") long id) throws SQLException {
        current(token);
        Course result = store.findCourse(id);
        if (result == null) throw missing("Không tìm thấy học phần.");
        return result;
    }

    @SocketRoute(operation = "CREATE", value = "/hoc-phan")
    public Course createCourse(@SocketToken String token, @SocketBody CourseRequest draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateCourse(draft);
        return store.createCourse(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/hoc-phan/{id}")
    public Course updateCourse(@SocketToken String token, @SocketPath("id") long id,
                               @SocketBody CourseRequest draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateCourse(draft);
        return store.updateCourse(id, clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/hoc-phan/{id}/status")
    public Course courseStatus(@SocketToken String token, @SocketPath("id") long id,
                               @SocketBody StatusRequest request) throws SQLException, BusinessException {
        requireEditor(current(token));
        return store.changeCourseStatus(id, status(request));
    }

    @SocketRoute(operation = "READ", value = "/khoa")
    public List<Faculty> faculties(@SocketToken String token) throws SQLException {
        current(token);
        return store.listFaculties();
    }

    @SocketRoute(operation = "READ", value = "/khoa/{id}")
    public Faculty faculty(@SocketToken String token, @SocketPath("id") long id) throws SQLException {
        current(token);
        Faculty result = store.findFaculty(id);
        if (result == null) throw missing("Không tìm thấy khoa.");
        return result;
    }

    @SocketRoute(operation = "CREATE", value = "/khoa")
    public Faculty createFaculty(@SocketToken String token, @SocketBody FacultyDraft draft)
            throws SQLException, ConflictException {
        requireEditor(current(token));
        validateFaculty(draft);
        return store.createFaculty(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/khoa/{id}")
    public Faculty updateFaculty(@SocketToken String token, @SocketPath("id") long id,
                                 @SocketBody FacultyDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateFaculty(draft);
        return store.updateFaculty(id, clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/khoa/{id}/status")
    public Faculty facultyStatus(@SocketToken String token, @SocketPath("id") long id,
                                 @SocketBody StatusRequest request) throws SQLException, BusinessException {
        requireEditor(current(token));
        return store.changeFacultyStatus(id, status(request));
    }

    private Session current(String token) throws SQLException {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }

    private static void requireEditor(Session session) {
        for (String role : EDIT_ROLES) if (role.equals(session.role())) return;
        throw SocketFailure.forbidden("Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static void validateSemester(SemesterDraft draft) {
        if (draft == null || blank(draft.code()) || blank(draft.name()) || blank(draft.schoolYear())
                || draft.startDate() == null || draft.endDate() == null)
            throw badRequest("Thiếu mã, tên, năm học hoặc ngày của học kỳ.");
        if (draft.code().length() > 30 || draft.name().length() > 200 || draft.schoolYear().length() > 20)
            throw badRequest("Mã học kỳ tối đa 30, tên tối đa 200 và năm học tối đa 20 ký tự.");
        if (!draft.endDate().isAfter(draft.startDate()))
            throw badRequest("Ngày kết thúc học kỳ phải sau ngày bắt đầu.");
    }

    private static void validateCourse(CourseRequest draft) {
        if (draft == null || blank(draft.code()) || blank(draft.name()) || draft.credits() == null
                || draft.facultyId() <= 0)
            throw badRequest("Thiếu mã, tên, số tín chỉ hoặc khoa của học phần.");
        if (draft.code().length() > 30 || draft.name().length() > 200)
            throw badRequest("Mã học phần tối đa 30 và tên tối đa 200 ký tự.");
        if (draft.credits().signum() <= 0 || draft.credits().stripTrailingZeros().scale() > 0
                || draft.credits().compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0)
            throw badRequest("Số tín chỉ phải là số nguyên dương trong phạm vi cho phép.");
    }

    private static void validateFaculty(FacultyDraft draft) {
        if (draft == null || blank(draft.code()) || blank(draft.name()))
            throw badRequest("Thiếu mã hoặc tên khoa.");
        if (draft.code().length() > 30 || draft.name().length() > 200)
            throw badRequest("Mã khoa tối đa 30 và tên khoa tối đa 200 ký tự.");
    }

    private static SemesterDraft clean(SemesterDraft draft) {
        return new SemesterDraft(draft.code().trim(), draft.name().trim(), draft.schoolYear().trim(),
                draft.startDate(), draft.endDate());
    }

    private static CourseDraft clean(CourseRequest draft) {
        return new CourseDraft(draft.code().trim(), draft.name().trim(), draft.credits().intValueExact(),
                draft.facultyId());
    }

    private static FacultyDraft clean(FacultyDraft draft) {
        return new FacultyDraft(draft.code().trim(), draft.name().trim());
    }

    private static String status(StatusRequest request) {
        if (request == null || request.status() == null) throw badRequest("Thiếu trạng thái.");
        if (!request.status().equals("HOAT_DONG") && !request.status().equals("NGUNG_HOAT_DONG"))
            throw badRequest("Trạng thái chỉ được là HOAT_DONG hoặc NGUNG_HOAT_DONG.");
        return request.status();
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static SocketFailure badRequest(String message) { return SocketFailure.badRequest(message); }
    private static SocketFailure missing(String message) { return SocketFailure.notFound(message); }
}
