package vn.quanlythuctap.server.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.CourseGradeRepository;
import vn.quanlythuctap.server.model.CourseGradeService;
import vn.quanlythuctap.server.model.CourseGradeService.Component;
import vn.quanlythuctap.server.model.CourseGradeService.RowDraft;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.List;

@RestController
@RequestMapping("/api")
public final class CourseGradeApiController {
    public record ComponentRequest(String name, java.math.BigDecimal maximum, java.math.BigDecimal weight) { }
    public record ConfigureRequest(long revision, List<ComponentRequest> components) { }
    public record DraftRequest(long revision, List<RowDraft> rows) { }
    public record DecisionRequest(long revision, boolean approve, String reason) { }
    public record PublishRequest(long revision) { }
    public record AdjustmentRequest(long revision, String reason) { }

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

    @GetMapping("/lop-hoc-phan/{classId}/bang-diem")
    public CourseGradeService.Sheet sheet(@RequestHeader(value="Authorization", required=false) String authorization,
                                          @PathVariable long classId)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        CourseClassStore.CourseClass courseClass = requireClass(classId);
        if (session.role().equals("GIANG_VIEN_HUONG_DAN")) requireAssigned(session, courseClass);
        else requirePdt(session);
        return grades.get(classId);
    }

    @PutMapping("/lop-hoc-phan/{classId}/bang-diem/thanh-phan")
    public CourseGradeService.Sheet configure(@RequestHeader(value="Authorization", required=false) String authorization,
                                              @PathVariable long classId, @RequestBody ConfigureRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu cấu hình thành phần đánh giá.");
        List<Component> components = request.components() == null ? List.of() : request.components().stream()
                .map(c -> c == null ? null : new Component(c.name(), c.maximum(), c.weight())).toList();
        return grades.configure(session.accountId(), classId, request.revision(), components);
    }

    @PutMapping("/lop-hoc-phan/{classId}/bang-diem")
    public CourseGradeService.Sheet saveDraft(@RequestHeader(value="Authorization", required=false) String authorization,
                                              @PathVariable long classId, @RequestBody DraftRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu dữ liệu nhập điểm.");
        return grades.saveDraft(session.accountId(), classId, request.revision(), request.rows());
    }

    @PostMapping("/lop-hoc-phan/{classId}/bang-diem/gui-duyet")
    public CourseGradeService.Sheet submit(@RequestHeader(value="Authorization", required=false) String authorization,
                                           @PathVariable long classId, @RequestBody PublishRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu phiên bản bảng điểm.");
        return grades.submit(session.accountId(), classId, request.revision());
    }

    @GetMapping("/bang-diem/cho-duyet")
    public List<CourseGradeService.Sheet> pending(@RequestHeader(value="Authorization", required=false) String authorization)
            throws RemoteException, SQLException {
        requirePdt(current(authorization));
        return grades.pending();
    }

    @PostMapping("/bang-diem/{classId}/quyet-dinh")
    public CourseGradeService.Sheet decide(@RequestHeader(value="Authorization", required=false) String authorization,
                                           @PathVariable long classId, @RequestBody DecisionRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requirePdt(session);
        if (request == null) throw badRequest("Thiếu quyết định duyệt.");
        return grades.decide(session.accountId(), classId, request.revision(), request.approve(), request.reason());
    }

    @PostMapping("/bang-diem/{classId}/cong-bo")
    public CourseGradeService.Sheet publish(@RequestHeader(value="Authorization", required=false) String authorization,
                                            @PathVariable long classId, @RequestBody PublishRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requirePdt(session);
        if (request == null) throw badRequest("Thiếu phiên bản bảng điểm.");
        return grades.publish(session.accountId(), classId, request.revision());
    }

    @PostMapping("/lop-hoc-phan/{classId}/bang-diem/dieu-chinh")
    public CourseGradeService.Sheet requestAdjustment(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable long classId, @RequestBody AdjustmentRequest request)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        if (!session.role().equals("GIANG_VIEN_HUONG_DAN"))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Chỉ giảng viên phụ trách được đề nghị điều chỉnh.");
        requireAssigned(session, requireClass(classId));
        if (request == null) throw badRequest("Thiếu lý do đề nghị điều chỉnh.");
        return grades.requestAdjustment(session.accountId(), classId, request.revision(), request.reason());
    }

    @GetMapping("/bang-diem/{classId}/thong-ke")
    public CourseGradeService.Stats stats(@RequestHeader(value="Authorization", required=false) String authorization,
                                          @PathVariable long classId,
                                          @RequestParam(required=false) java.math.BigDecimal nguongDat)
            throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        requirePdt(session);
        requireClass(classId);
        return grades.stats(classId, nguongDat);
    }

    @GetMapping("/bang-diem/{classId}/lich-su")
    public List<CourseGradeRepository.History> history(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable long classId) throws RemoteException, SQLException, BusinessException {
        Session session = current(authorization);
        CourseClassStore.CourseClass courseClass = requireClass(classId);
        if (session.role().equals("GIANG_VIEN_HUONG_DAN")) requireAssigned(session, courseClass);
        else requirePdt(session);
        return grades.history(classId);
    }

    @GetMapping("/bang-diem/thong-ke-hoc-ky")
    public Object semesterStats(@RequestHeader(value="Authorization",required=false)String auth,@RequestParam long semesterId,@RequestParam(required=false)java.math.BigDecimal nguongDat)throws Exception {
        requirePdt(current(auth));var rows=new java.util.ArrayList<CourseGradeService.Stats>();for(var c:classes.list(semesterId,null,null,null,"",null))rows.add(grades.stats(c.id(),nguongDat));
        int total=rows.stream().mapToInt(CourseGradeService.Stats::totalStudents).sum(),withGrade=rows.stream().mapToInt(CourseGradeService.Stats::withGrade).sum(),without=rows.stream().mapToInt(CourseGradeService.Stats::withoutGrade).sum(),excused=rows.stream().mapToInt(CourseGradeService.Stats::excusedAbsent).sum(),passed=rows.stream().mapToInt(CourseGradeService.Stats::passed).sum();
        var result=new java.util.LinkedHashMap<String,Object>();result.put("semesterId",semesterId);result.put("classes",rows);result.put("totalStudents",total);result.put("withGrade",withGrade);result.put("withoutGrade",without);result.put("excusedAbsent",excused);result.put("passed",passed);result.put("passingThreshold",nguongDat);result.put("passRate",nguongDat==null||withGrade==0?null:java.math.BigDecimal.valueOf(passed*100L).divide(java.math.BigDecimal.valueOf(withGrade),2,java.math.RoundingMode.HALF_UP));return result;
    }
    private Session current(String authorization) throws RemoteException {
        try { return sessions.currentSession(AuthApiController.token(authorization)); }
        catch (BusinessException e) { throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage()); }
    }

    private CourseClassStore.CourseClass requireClass(long classId) throws SQLException {
        CourseClassStore.CourseClass courseClass = classes.find(classId);
        if (courseClass == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy lớp học phần.");
        return courseClass;
    }

    private static void requireAssigned(Session session, CourseClassStore.CourseClass courseClass) {
        if (!session.role().equals("GIANG_VIEN_HUONG_DAN")) requirePdt(session);
        else if (courseClass.teacher() == null || courseClass.teacher().accountId() != session.accountId())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bạn chỉ được nhập điểm lớp học phần được phân công.");
    }

    private static void requirePdt(Session session) {
        for (String role : PDT_ROLES) if (role.equals(session.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Vai trò hiện tại không được phép thao tác bảng điểm.");
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
