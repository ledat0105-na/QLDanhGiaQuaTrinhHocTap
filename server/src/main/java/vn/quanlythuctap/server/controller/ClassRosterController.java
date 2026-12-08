package vn.quanlythuctap.server.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.List;

@RestController
@RequestMapping("/api/lop-hoc-phan/{id}/sinh-vien")
public final class ClassRosterController {
    public record StatusRequest(String status) {}

    private static final String TEACHER_ROLE = "GIANG_VIEN_HUONG_DAN";
    private static final String[] EDIT_ROLES =
            {"NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI"};

    private final ClassRosterStore roster;
    private final CourseClassStore classes;
    private final InternshipController sessions;

    public ClassRosterController(ClassRosterStore roster, CourseClassStore classes, InternshipController sessions) {
        this.roster = roster;
        this.classes = classes;
        this.sessions = sessions;
    }

    @GetMapping
    public List<ClassRosterStore.Enrollment> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long id, @RequestParam(defaultValue = "false") boolean includeDaRut)
            throws RemoteException, SQLException {
        Session session = requireViewer(current(authorization));
        if (includeDaRut) requireEditor(session);
        requireAssignedClass(session, id);
        return roster.list(id, includeDaRut);
    }

    @PostMapping
    public List<ClassRosterStore.Enrollment> add(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long id, @RequestBody(required = false) List<String> maSinhVien)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        requireClass(id);
        return roster.addStudents(id, maSinhVien);
    }

    @PutMapping("/{studentId}/status")
    public ClassRosterStore.Enrollment changeStatus(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long id, @PathVariable long studentId, @RequestBody StatusRequest request)
            throws RemoteException, SQLException, BusinessException, ConflictException {
        requireEditor(current(authorization));
        requireClass(id);
        if (studentId <= 0) throw badRequest("Mã sinh viên phải là số dương.");
        if (request == null || request.status() == null)
            throw badRequest("Thiếu trạng thái đăng ký sinh viên.");
        if (!request.status().equals("DANG_HOC") && !request.status().equals("DA_RUT"))
            throw badRequest("Trạng thái đăng ký chỉ được là DANG_HOC hoặc DA_RUT.");
        return roster.changeStatus(id, studentId, request.status());
    }

    private void requireAssignedClass(Session session, long classId) throws SQLException {
        CourseClass courseClass = requireClass(classId);
        if (session.role().equals(TEACHER_ROLE)
                && (courseClass.teacher() == null || courseClass.teacher().accountId() != session.accountId()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Bạn không được xem danh sách sinh viên của lớp chưa được phân công cho mình.");
    }

    private CourseClass requireClass(long classId) throws SQLException {
        CourseClass courseClass = classes.find(classId);
        if (courseClass == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp học phần.");
        return courseClass;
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

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
