package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api/lop-hoc-phan/{id}/sinh-vien")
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

    @SocketRoute(operation = "READ", value = "")
    public List<ClassRosterStore.Enrollment> list(
            @SocketToken String token,
            @SocketPath("id") long id,
            @SocketParam(value = "includeDaRut", defaultValue = "false") boolean includeDaRut)
            throws SQLException {
        Session session = requireViewer(current(token));
        if (includeDaRut) requireEditor(session);
        requireAssignedClass(session, id);
        return roster.list(id, includeDaRut);
    }

    @SocketRoute(operation = "CREATE", value = "")
    public List<ClassRosterStore.Enrollment> add(
            @SocketToken String token,
            @SocketPath("id") long id,
            @SocketBody(required = false) List<String> maSinhVien)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        requireClass(id);
        return roster.addStudents(id, maSinhVien);
    }

    @SocketRoute(operation = "UPDATE", value = "/{studentId}/status")
    public ClassRosterStore.Enrollment changeStatus(
            @SocketToken String token,
            @SocketPath("id") long id,
            @SocketPath("studentId") long studentId,
            @SocketBody StatusRequest request)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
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
            throw SocketFailure.forbidden(
                    "Bạn không được xem danh sách sinh viên của lớp chưa được phân công cho mình.");
    }

    private CourseClass requireClass(long classId) throws SQLException {
        CourseClass courseClass = classes.find(classId);
        if (courseClass == null)
            throw SocketFailure.notFound("Không tìm thấy lớp học phần.");
        return courseClass;
    }

    private Session current(String token) throws SQLException {
        try { return sessions.currentSession(AuthApiController.requireToken(token)); }
        catch (BusinessException e) { throw SocketFailure.unauthorized(e.getMessage()); }
    }

    private static Session requireViewer(Session session) {
        if (session.role().equals(TEACHER_ROLE)) return session;
        requireEditor(session);
        return session;
    }

    private static void requireEditor(Session session) {
        for (String role : EDIT_ROLES) if (role.equals(session.role())) return;
        throw SocketFailure.forbidden("Vai trò hiện tại không được phép thực hiện thao tác này.");
    }

    private static SocketFailure badRequest(String message) { return SocketFailure.badRequest(message); }
}
