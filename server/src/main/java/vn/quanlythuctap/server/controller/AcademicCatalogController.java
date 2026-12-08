package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore.*;

@RestController
@RequestMapping("/api")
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

    @GetMapping("/hoc-ky")
    public List<Semester> semesters(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        current(authorization);
        return store.listSemesters();
    }

    @GetMapping("/hoc-ky/{id}")
    public Semester semester(@RequestHeader(value = "Authorization", required = false) String authorization,
                             @PathVariable long id) throws RemoteException, SQLException {
        current(authorization);
        Semester result = store.findSemester(id);
        if (result == null) throw missing("Không tìm thấy học kỳ.");
        return result;
    }

    @PostMapping("/hoc-ky")
    public Semester createSemester(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @RequestBody SemesterDraft draft)
            throws RemoteException, SQLException, ConflictException {
        requireEditor(current(authorization));
        validateSemester(draft);
        return store.createSemester(clean(draft));
    }

    @PutMapping("/hoc-ky/{id}")
    public Semester updateSemester(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable long id, @RequestBody SemesterDraft draft)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validateSemester(draft);
        return store.updateSemester(id, clean(draft));
    }

    @PutMapping("/hoc-ky/{id}/status")
    public Semester semesterStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                                   @PathVariable long id, @RequestBody StatusRequest request)
            throws RemoteException, SQLException, BusinessException {
        requireEditor(current(authorization));
        return store.changeSemesterStatus(id, status(request));
    }

    @GetMapping("/hoc-phan")
    public List<Course> courses(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        current(authorization);
        return store.listCourses();
    }

    @GetMapping("/hoc-phan/{id}")
    public Course course(@RequestHeader(value = "Authorization", required = false) String authorization,
                         @PathVariable long id) throws RemoteException, SQLException {
        current(authorization);
        Course result = store.findCourse(id);
        if (result == null) throw missing("Không tìm thấy học phần.");
        return result;
    }

    @PostMapping("/hoc-phan")
    public Course createCourse(@RequestHeader(value = "Authorization", required = false) String authorization,
                               @RequestBody CourseRequest draft)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validateCourse(draft);
        return store.createCourse(clean(draft));
    }

    @PutMapping("/hoc-phan/{id}")
    public Course updateCourse(@RequestHeader(value = "Authorization", required = false) String authorization,
                               @PathVariable long id, @RequestBody CourseRequest draft)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validateCourse(draft);
        return store.updateCourse(id, clean(draft));
    }

    @PutMapping("/hoc-phan/{id}/status")
    public Course courseStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                               @PathVariable long id, @RequestBody StatusRequest request)
            throws RemoteException, SQLException, BusinessException {
        requireEditor(current(authorization));
        return store.changeCourseStatus(id, status(request));
    }

    @GetMapping("/khoa")
    public List<Faculty> faculties(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        current(authorization);
        return store.listFaculties();
    }

    @GetMapping("/khoa/{id}")
    public Faculty faculty(@RequestHeader(value = "Authorization", required = false) String authorization,
                           @PathVariable long id) throws RemoteException, SQLException {
        current(authorization);
        Faculty result = store.findFaculty(id);
        if (result == null) throw missing("Không tìm thấy khoa.");
        return result;
    }

    @PostMapping("/khoa")
    public Faculty createFaculty(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @RequestBody FacultyDraft draft)
            throws RemoteException, SQLException, ConflictException {
        requireEditor(current(authorization));
        validateFaculty(draft);
        return store.createFaculty(clean(draft));
    }

    @PutMapping("/khoa/{id}")
    public Faculty updateFaculty(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @PathVariable long id, @RequestBody FacultyDraft draft)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validateFaculty(draft);
        return store.updateFaculty(id, clean(draft));
    }

    @PutMapping("/khoa/{id}/status")
    public Faculty facultyStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @PathVariable long id, @RequestBody StatusRequest request)
            throws RemoteException, SQLException, BusinessException {
        requireEditor(current(authorization));
        return store.changeFacultyStatus(id, status(request));
    }

    private Session current(String authorization) throws RemoteException {
        try {
            return sessions.currentSession(AuthApiController.token(authorization));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    private static void requireEditor(Session session) {
        for (String role : EDIT_ROLES) if (role.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Vai trò hiện tại không được phép thực hiện thao tác này.");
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
    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private static ResponseStatusException missing(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
