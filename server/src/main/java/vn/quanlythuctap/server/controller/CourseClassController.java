package vn.quanlythuctap.server.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.model.CourseClassStore.Draft;
import vn.quanlythuctap.server.model.CourseClassStore.Teacher;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.List;

@RestController
@RequestMapping("/api")
public final class CourseClassController {
    public record ClassRequest(String code, Long hocKyId, Long hocPhanId) {
    }

    public record TeacherRequest(Long giangVienId) {
    }

    public record StatusRequest(String status) {
    }

    private static final String TEACHER_ROLE = "GIANG_VIEN_HUONG_DAN";
    private static final String[] EDIT_ROLES =
            {"NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI"};

    private final CourseClassStore store;
    private final InternshipController sessions;

    public CourseClassController(CourseClassStore store, InternshipController sessions) {
        this.store = store;
        this.sessions = sessions;
    }

    @GetMapping("/lop-hoc-phan")
    public List<CourseClass> list(@RequestHeader(value = "Authorization", required = false) String authorization,
                                  @RequestParam(required = false) Long hocKyId,
                                  @RequestParam(required = false) Long hocPhanId,
                                  @RequestParam(required = false) Long khoaId,
                                  @RequestParam(required = false) Long giangVienId,
                                  @RequestParam(required = false) String q)
            throws RemoteException, SQLException {
        Session session = requireViewer(current(authorization));
        Long assignedTeacherId = session.role().equals(TEACHER_ROLE) ? session.accountId() : null;
        return store.list(hocKyId, hocPhanId, khoaId, giangVienId, q, assignedTeacherId);
    }

    @GetMapping("/lop-hoc-phan/{id}")
    public CourseClass detail(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @PathVariable long id) throws RemoteException, SQLException {
        Session session = requireViewer(current(authorization));
        CourseClass result = store.find(id);
        if (result == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp học phần.");
        if (session.role().equals(TEACHER_ROLE)
                && (result.teacher() == null || result.teacher().accountId() != session.accountId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn không được xem lớp học phần chưa được phân công cho mình.");
        return result;
    }

    @PostMapping("/lop-hoc-phan")
    public CourseClass create(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @RequestBody ClassRequest request)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validate(request);
        return store.create(clean(request));
    }

    @PutMapping("/lop-hoc-phan/{id}")
    public CourseClass update(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @PathVariable long id, @RequestBody ClassRequest request)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        validate(request);
        return store.update(id, clean(request));
    }

    @PutMapping("/lop-hoc-phan/{id}/giang-vien")
    public CourseClass assignTeacher(@RequestHeader(value = "Authorization", required = false) String authorization,
                                     @PathVariable long id, @RequestBody TeacherRequest request)
            throws RemoteException, SQLException, BusinessException {
        requireEditor(current(authorization));
        if (request == null) throw badRequest("Thiếu thông tin giảng viên cần gán.");
        if (request.giangVienId() != null && request.giangVienId() <= 0)
            throw badRequest("Mã tài khoản giảng viên phải là số dương hoặc null để bỏ gán.");
        return store.assignTeacher(id, request.giangVienId());
    }

    @PutMapping("/lop-hoc-phan/{id}/status")
    public CourseClass changeStatus(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable long id, @RequestBody StatusRequest request)
            throws RemoteException, SQLException, BusinessException {
        requireEditor(current(authorization));
        if (request == null || request.status() == null) throw badRequest("Thiếu trạng thái lớp học phần.");
        if (!request.status().equals("HOAT_DONG") && !request.status().equals("NGUNG_HOAT_DONG"))
            throw badRequest("Trạng thái chỉ được là HOAT_DONG hoặc NGUNG_HOAT_DONG.");
        return store.changeStatus(id, request.status());
    }

    @GetMapping("/giang-vien")
    public List<Teacher> teachers(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        requireEditor(current(authorization));
        return store.listTeachers();
    }

    private Session current(String authorization) throws RemoteException {
        try {
            return sessions.currentSession(AuthApiController.token(authorization));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }

    private static Session requireViewer(Session session) {
        if (session.role().equals(TEACHER_ROLE)) return session;
        requireEditor(session);
        return session;
    }

    private static void requireEditor(Session session) {
        for (String role : EDIT_ROLES) if (role.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static void validate(ClassRequest request) {
        if (request == null || blank(request.code()) || request.hocKyId() == null || request.hocPhanId() == null)
            throw badRequest("Thiếu mã lớp, học kỳ hoặc học phần.");
        if (request.code().trim().length() > 30)
            throw badRequest("Mã lớp tối đa 30 ký tự.");
        if (request.hocKyId() <= 0 || request.hocPhanId() <= 0)
            throw badRequest("Mã học kỳ và học phần phải là số dương.");
    }

    private static Draft clean(ClassRequest request) {
        return new Draft(request.code().trim(), request.hocKyId(), request.hocPhanId());
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
