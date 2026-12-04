package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;
import vn.quanlythuctap.server.model.CourseClassStore.Draft;
import vn.quanlythuctap.server.model.CourseClassStore.Teacher;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api")
public final class CourseClassController {
    public record ClassRequest(String code, Long hocKyId, Long hocPhanId) {}
    public record TeacherRequest(Long giangVienId) {}
    public record StatusRequest(String status) {}

    private static final String TEACHER_ROLE = "GIANG_VIEN_HUONG_DAN";
    private static final String[] EDIT_ROLES =
            {"NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "GIAO_VU", "QUAN_TRI"};

    private final CourseClassStore store;
    private final InternshipController sessions;

    public CourseClassController(CourseClassStore store, InternshipController sessions) {
        this.store = store;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/lop-hoc-phan")
    public List<CourseClass> list(@SocketToken String token,
                                  @SocketParam(value = "hocKyId", required = false) Long hocKyId,
                                  @SocketParam(value = "hocPhanId", required = false) Long hocPhanId,
                                  @SocketParam(value = "khoaId", required = false) Long khoaId,
                                  @SocketParam(value = "giangVienId", required = false) Long giangVienId,
                                  @SocketParam(value = "q", required = false) String q) throws SQLException {
        Session session = requireViewer(current(token));
        Long assignedTeacherId = session.role().equals(TEACHER_ROLE) ? session.accountId() : null;
        return store.list(hocKyId, hocPhanId, khoaId, giangVienId, q, assignedTeacherId);
    }

    @SocketRoute(operation = "READ", value = "/lop-hoc-phan/{id}")
    public CourseClass detail(@SocketToken String token, @SocketPath("id") long id) throws SQLException {
        Session session = requireViewer(current(token));
        CourseClass result = store.find(id);
        if (result == null) throw SocketFailure.notFound("Không tìm thấy lớp học phần.");
        if (session.role().equals(TEACHER_ROLE)
                && (result.teacher() == null || result.teacher().accountId() != session.accountId()))
            throw SocketFailure.forbidden("Bạn không được xem lớp học phần chưa được phân công cho mình.");
        return result;
    }

    @SocketRoute(operation = "CREATE", value = "/lop-hoc-phan")
    public CourseClass create(@SocketToken String token, @SocketBody ClassRequest request)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validate(request);
        return store.create(clean(request));
    }

    @SocketRoute(operation = "UPDATE", value = "/lop-hoc-phan/{id}")
    public CourseClass update(@SocketToken String token, @SocketPath("id") long id,
                              @SocketBody ClassRequest request)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validate(request);
        return store.update(id, clean(request));
    }

    @SocketRoute(operation = "UPDATE", value = "/lop-hoc-phan/{id}/giang-vien")
    public CourseClass assignTeacher(@SocketToken String token, @SocketPath("id") long id,
                                     @SocketBody TeacherRequest request) throws SQLException, BusinessException {
        requireEditor(current(token));
        if (request == null) throw badRequest("Thiếu thông tin giảng viên cần gán.");
        if (request.giangVienId() != null && request.giangVienId() <= 0)
            throw badRequest("Mã tài khoản giảng viên phải là số dương hoặc null để bỏ gán.");
        return store.assignTeacher(id, request.giangVienId());
    }

    @SocketRoute(operation = "UPDATE", value = "/lop-hoc-phan/{id}/status")
    public CourseClass changeStatus(@SocketToken String token, @SocketPath("id") long id,
                                    @SocketBody StatusRequest request) throws SQLException, BusinessException {
        requireEditor(current(token));
        if (request == null || request.status() == null) throw badRequest("Thiếu trạng thái lớp học phần.");
        if (!request.status().equals("HOAT_DONG") && !request.status().equals("NGUNG_HOAT_DONG"))
            throw badRequest("Trạng thái chỉ được là HOAT_DONG hoặc NGUNG_HOAT_DONG.");
        return store.changeStatus(id, request.status());
    }

    @SocketRoute(operation = "READ", value = "/giang-vien")
    public List<Teacher> teachers(@SocketToken String token) throws SQLException {
        requireEditor(current(token));
        return store.listTeachers();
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

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static SocketFailure badRequest(String message) { return SocketFailure.badRequest(message); }
}
