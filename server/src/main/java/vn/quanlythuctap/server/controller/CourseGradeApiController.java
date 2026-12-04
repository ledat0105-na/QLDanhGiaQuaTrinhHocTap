package vn.quanlythuctap.server.controller;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseGradeRepository;
import vn.quanlythuctap.server.model.CourseGradeService;
import vn.quanlythuctap.server.model.CourseGradeService.Component;
import vn.quanlythuctap.server.model.CourseGradeService.RowDraft;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api")
public final class CourseGradeApiController {
    public record ComponentRequest(String name, BigDecimal maximum, BigDecimal weight) {}
    public record ConfigureRequest(long revision, List<ComponentRequest> components) {}
    public record DraftRequest(long revision, List<RowDraft> rows) {}
    public record DecisionRequest(long revision, boolean approve, String reason) {}
    public record PublishRequest(long revision) {}
    public record AdjustmentRequest(long revision, String reason) {}

    private static final String[] PDT_ROLES = {"NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO"};
    private final CourseGradeService grades;
    private final CourseClassStore classes;
    private final InternshipController sessions;

    public CourseGradeApiController(CourseGradeService grades, CourseClassStore classes,
                                    InternshipController sessions) {
        this.grades = grades;
        this.classes = classes;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/lop-hoc-phan/{classId}/bang-diem")
    public CourseGradeService.Sheet sheet(@SocketToken String token, @SocketPath("classId") long classId)
            throws SQLException, BusinessException {
        Session session = current(token);
        CourseClassStore.CourseClass courseClass = requireClass(classId);
        if (session.role().equals("GIANG_VIEN_HUONG_DAN")) requireAssigned(session, courseClass);
        else requirePdt(session);
        return grades.get(classId);
    }

    @SocketRoute(operation = "UPDATE", value = "/lop-hoc-phan/{classId}/bang-diem/thanh-phan")
    public CourseGradeService.Sheet configure(@SocketToken String token,
                                              @SocketPath("classId") long classId,
                                              @SocketBody ConfigureRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu cấu hình thành phần đánh giá.");
        List<Component> components = request.components() == null ? List.of() : request.components().stream()
                .map(c -> c == null ? null : new Component(c.name(), c.maximum(), c.weight())).toList();
        return grades.configure(session.accountId(), classId, request.revision(), components);
    }

    @SocketRoute(operation = "UPDATE", value = "/lop-hoc-phan/{classId}/bang-diem")
    public CourseGradeService.Sheet saveDraft(@SocketToken String token,
                                              @SocketPath("classId") long classId,
                                              @SocketBody DraftRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu dữ liệu nhập điểm.");
        return grades.saveDraft(session.accountId(), classId, request.revision(), request.rows());
    }

    @SocketRoute(operation = "CREATE", value = "/lop-hoc-phan/{classId}/bang-diem/gui-duyet")
    public CourseGradeService.Sheet submit(@SocketToken String token,
                                           @SocketPath("classId") long classId,
                                           @SocketBody PublishRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu phiên bản bảng điểm.");
        return grades.submit(session.accountId(), classId, request.revision());
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/cho-duyet")
    public List<CourseGradeService.Sheet> pending(@SocketToken String token) throws SQLException {
        requirePdt(current(token));
        return grades.pending();
    }

    @SocketRoute(operation = "CREATE", value = "/bang-diem/{classId}/quyet-dinh")
    public CourseGradeService.Sheet decide(@SocketToken String token,
                                           @SocketPath("classId") long classId,
                                           @SocketBody DecisionRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requirePdt(session);
        if (request == null) throw badRequest("Thiếu quyết định duyệt.");
        return grades.decide(session.accountId(), classId, request.revision(), request.approve(), request.reason());
    }

    @SocketRoute(operation = "CREATE", value = "/bang-diem/{classId}/cong-bo")
    public CourseGradeService.Sheet publish(@SocketToken String token,
                                            @SocketPath("classId") long classId,
                                            @SocketBody PublishRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        requirePdt(session);
        if (request == null) throw badRequest("Thiếu phiên bản bảng điểm.");
        return grades.publish(session.accountId(), classId, request.revision());
    }

    @SocketRoute(operation = "CREATE", value = "/lop-hoc-phan/{classId}/bang-diem/dieu-chinh")
    public CourseGradeService.Sheet requestAdjustment(
            @SocketToken String token,
            @SocketPath("classId") long classId,
            @SocketBody AdjustmentRequest request)
            throws SQLException, BusinessException {
        Session session = current(token);
        if (!session.role().equals("GIANG_VIEN_HUONG_DAN"))
            throw SocketFailure.forbidden("Chỉ giảng viên phụ trách được đề nghị điều chỉnh.");
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu lý do đề nghị điều chỉnh.");
        return grades.requestAdjustment(session.accountId(), classId, request.revision(), request.reason());
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/{classId}/thong-ke")
    public CourseGradeService.Stats stats(@SocketToken String token,
                                          @SocketPath("classId") long classId,
                                          @SocketParam(value = "nguongDat", required = false) BigDecimal nguongDat)
            throws SQLException, BusinessException {
        Session session = current(token);
        requirePdt(session);
        requireClass(classId);
        return grades.stats(classId, nguongDat);
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/{classId}/lich-su")
    public List<CourseGradeRepository.History> history(
            @SocketToken String token,
            @SocketPath("classId") long classId) throws SQLException, BusinessException {
        Session session = current(token);
        CourseClassStore.CourseClass courseClass = requireClass(classId);
        if (session.role().equals("GIANG_VIEN_HUONG_DAN")) requireAssigned(session, courseClass);
        else requirePdt(session);
        return grades.history(classId);
    }

    @SocketRoute(operation = "READ", value = "/bang-diem/thong-ke-hoc-ky")
    public Object semesterStats(@SocketToken String token,
                                @SocketParam("semesterId") long semesterId,
                                @SocketParam(value = "nguongDat", required = false) BigDecimal nguongDat) throws Exception {
        requirePdt(current(token));
        var rows = new java.util.ArrayList<CourseGradeService.Stats>();
        for (var c : classes.list(semesterId, null, null, null, "", null)) rows.add(grades.stats(c.id(), nguongDat));
        int total = rows.stream().mapToInt(CourseGradeService.Stats::totalStudents).sum(),
                withGrade = rows.stream().mapToInt(CourseGradeService.Stats::withGrade).sum(),
                without = rows.stream().mapToInt(CourseGradeService.Stats::withoutGrade).sum(),
                excused = rows.stream().mapToInt(CourseGradeService.Stats::excusedAbsent).sum(),
                passed = rows.stream().mapToInt(CourseGradeService.Stats::passed).sum();
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("semesterId", semesterId);
        result.put("classes", rows);
        result.put("totalStudents", total);
        result.put("withGrade", withGrade);
        result.put("withoutGrade", without);
        result.put("excusedAbsent", excused);
        result.put("passed", passed);
        result.put("passingThreshold", nguongDat);
        result.put("passRate", nguongDat == null || withGrade == 0 ? null
                : BigDecimal.valueOf(passed * 100L).divide(BigDecimal.valueOf(withGrade), 2, java.math.RoundingMode.HALF_UP));
        return result;
    }

    private Session current(String token) throws SQLException {
        try { return sessions.currentSession(AuthApiController.requireToken(token)); }
        catch (BusinessException e) { throw SocketFailure.unauthorized(e.getMessage()); }
    }

    private CourseClassStore.CourseClass requireClass(long classId) throws SQLException {
        CourseClassStore.CourseClass courseClass = classes.find(classId);
        if (courseClass == null) throw SocketFailure.notFound("Không tìm thấy lớp học phần.");
        return courseClass;
    }

    private static void requireAssigned(Session session, CourseClassStore.CourseClass courseClass) {
        if (!session.role().equals("GIANG_VIEN_HUONG_DAN")) requirePdt(session);
        else if (courseClass.teacher() == null || courseClass.teacher().accountId() != session.accountId())
            throw SocketFailure.forbidden("Bạn chỉ được nhập điểm lớp học phần được phân công.");
    }

    private static void requirePdt(Session session) {
        for (String role : PDT_ROLES) if (role.equals(session.role())) return;
        throw SocketFailure.forbidden("Vai trò hiện tại không được phép thao tác bảng điểm.");
    }

    private static SocketFailure badRequest(String message) { return SocketFailure.badRequest(message); }
}
