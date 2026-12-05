package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore.*;
import vn.quanlythuctap.server.model.Passwords;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.*;
import vn.quanlythuctap.server.ServerConsoleLog;
import vn.quanlythuctap.server.socket.*;

/** Role-checked Socket endpoints for the HV-01, HV-02 and HV-03 administration screens. */
@SocketEndpoint("/api/hoc-vu")
public final class AcademicManagementController {
    private static final String[] EDITORS={"NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","QUAN_TRI"};
    private static final String[] ROLES={"SINH_VIEN","GIAO_VU","PHO_KHOA","TRUONG_KHOA","NHAN_VIEN_DAO_TAO",
            "PHO_PHONG_DAO_TAO","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","HANH_CHINH","BAN_GIAM_HIEU",
            "GIANG_VIEN_HUONG_DAN","DON_VI_THUC_TAP","NGUOI_TIEP_NHAN","NGUOI_QUAN_LY_THUC_TAP","NGUOI_HUONG_DAN","QUAN_TRI"};

    private final WorkflowStore workflow;
    private final AcademicCatalogStore catalog;
    private final InternshipController sessions;

    public AcademicManagementController(WorkflowStore workflow, AcademicCatalogStore catalog, InternshipController sessions) {
        this.workflow = workflow;
        this.catalog = catalog;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/don-vi")
    public List<CampusUnit> units(@SocketToken String token) throws SQLException {
        requireEditor(current(token));
        return catalog.listCampusUnits();
    }

    @SocketRoute(operation = "CREATE", value = "/don-vi")
    public CampusUnit createUnit(@SocketToken String token, @SocketBody CampusUnitDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateUnit(draft);
        return catalog.createCampusUnit(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/don-vi/{id}")
    public CampusUnit updateUnit(@SocketToken String token, @SocketPath("id") long id,
                                 @SocketBody CampusUnitDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateUnit(draft);
        return catalog.updateCampusUnit(id, clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/don-vi/{id}/status")
    public CampusUnit unitStatus(@SocketToken String token, @SocketPath("id") long id,
                                 @SocketBody Status status) throws SQLException, BusinessException {
        requireEditor(current(token));
        return catalog.changeCampusUnitStatus(id, status(status));
    }

    @SocketRoute(operation = "READ", value = "/don-vi-thuc-tap")
    public List<ManagedOrganisation> organisations(@SocketToken String token) throws SQLException {
        requireEditor(current(token));
        return workflow.listManagedOrganisations();
    }

    @SocketRoute(operation = "CREATE", value = "/don-vi-thuc-tap")
    public ManagedOrganisation createOrganisation(@SocketToken String token, @SocketBody OrganisationDraft draft)
            throws SQLException, ConflictException {
        requireEditor(current(token));
        validateOrganisation(draft);
        return workflow.createManagedOrganisation(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/don-vi-thuc-tap/{id}")
    public ManagedOrganisation updateOrganisation(@SocketToken String token, @SocketPath("id") long id,
                                                  @SocketBody OrganisationDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireEditor(current(token));
        validateOrganisation(draft);
        return workflow.updateManagedOrganisation(id, clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/don-vi-thuc-tap/{id}/status")
    public ManagedOrganisation organisationStatus(@SocketToken String token, @SocketPath("id") long id,
                                                  @SocketBody Status status) throws SQLException, BusinessException {
        requireEditor(current(token));
        return workflow.changeManagedOrganisationStatus(id, status(status));
    }

    @SocketRoute(operation = "READ", value = "/tai-khoan")
    public List<ManagedAccount> accounts(@SocketToken String token) throws SQLException {
        requireAdmin(current(token));
        return workflow.listManagedAccounts();
    }

    @SocketRoute(operation = "CREATE", value = "/tai-khoan")
    public ManagedAccount createAccount(@SocketToken String token, @SocketBody AccountDraft draft)
            throws SQLException, BusinessException, ConflictException {
        requireAdmin(current(token));
        validateAccount(draft, true);
        return workflow.createManagedAccount(clean(draft, "HOAT_DONG"));
    }

    @SocketRoute(operation = "UPDATE", value = "/tai-khoan/{id}")
    public ManagedAccount updateAccount(@SocketToken String token, @SocketPath("id") long id,
                                        @SocketBody AccountDraft draft)
            throws SQLException, BusinessException, ConflictException {
        Session actor = current(token);
        requireAdmin(actor);
        validateAccount(draft, false);
        validateStudentStatus(draft.status());
        String status = draft.status();
        if (actor.accountId() == id && status.equals("BI_KHOA"))
            throw bad("Không thể tự khóa tài khoản đang đăng nhập.");
        return workflow.updateManagedAccount(id, clean(draft, status));
    }

    @SocketRoute(operation = "READ", value = "/sinh-vien")
    public List<StudentProfile> students(@SocketToken String token,
                                         @SocketParam(value = "q", required = false) String q,
                                         @SocketParam(value = "facultyId", required = false) Long facultyId)
            throws SQLException, BusinessException {
        var actor = current(token);
        requireEditor(actor);
        long faculty = workflow.scopedFaculty(actor.accountId(), facultyId == null ? 0 : facultyId);
        return workflow.listStudentProfiles(q, faculty <= 0 ? null : faculty);
    }

    @SocketRoute(operation = "CREATE", value = "/sinh-vien")
    public StudentProfile createStudent(@SocketToken String token, @SocketBody StudentDraft draft)
            throws SQLException, BusinessException, ConflictException {
        var actor = current(token);
        requireEditor(actor);
        validateStudent(draft, true);
        workflow.requireFacultyScope(actor.accountId(), draft.facultyId());
        return workflow.createStudentProfile(clean(draft));
    }

    @SocketRoute(operation = "UPDATE", value = "/sinh-vien/{id}")
    public StudentProfile updateStudent(@SocketToken String token, @SocketPath("id") long id,
                                        @SocketBody StudentDraft draft)
            throws SQLException, BusinessException, ConflictException {
        var actor = current(token);
        requireEditor(actor);
        validateStudent(draft, false);
        var old = workflow.listStudentProfiles("", null).stream()
                .filter(s -> s.id() == id).findFirst()
                .orElseThrow(() -> bad("Không tìm thấy sinh viên."));
        workflow.requireFacultyScope(actor.accountId(), old.facultyId());
        workflow.requireFacultyScope(actor.accountId(), draft.facultyId());
        return workflow.updateStudentProfile(id, clean(draft));
    }

    @SocketRoute(operation = "READ", value = "/console-log")
    public List<ServerConsoleLog.Entry> consoleLog(@SocketToken String token,
                                                   @SocketParam(value = "since", required = false, defaultValue = "0") long since)
            throws SQLException {
        requireAdmin(current(token));
        return ServerConsoleLog.listSince(since);
    }

    @SocketRoute(operation = "CREATE", value = "/console-log/clear")
    public Status clearConsoleLog(@SocketToken String token) throws SQLException {
        requireAdmin(current(token));
        ServerConsoleLog.clear();
        return new Status("CLEARED");
    }

    public record Status(String status) {}

    private Session current(String token) throws SQLException {
        try { return sessions.currentSession(AuthApiController.requireToken(token)); }
        catch (BusinessException e) { throw SocketFailure.unauthorized(e.getMessage()); }
    }
    private static void requireEditor(Session session) { for (String role : EDITORS) if (role.equals(session.role())) return; throw forbidden(); }
    private static void requireAdmin(Session session) { if (!session.role().equals("QUAN_TRI")) throw forbidden(); }
    private static SocketFailure forbidden() { return SocketFailure.forbidden("Vai trò hiện tại không được phép quản lý dữ liệu học vụ."); }

    private void validateAccount(AccountDraft d, boolean creating) throws SQLException {
        if (d == null || blank(d.username()) || blank(d.fullName()) || blank(d.email()) || blank(d.role())) throw bad("Thiếu tên đăng nhập, họ tên, email hoặc vai trò.");
        if (d.username().length() > 100 || d.fullName().length() > 150 || d.email().length() > 200) throw bad("Độ dài tên đăng nhập, họ tên hoặc email vượt giới hạn.");
        if (!d.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw bad("Email không đúng định dạng.");
        if (!List.of(ROLES).contains(d.role())) throw bad("Vai trò không hợp lệ.");
        if ((d.role().equals("SINH_VIEN") || d.role().equals("TRUONG_KHOA") || d.role().equals("PHO_KHOA") || d.role().equals("GIAO_VU")) && d.facultyId() == null)
            throw bad("Vai trò này cần được gắn phạm vi Khoa.");
        if ((d.role().equals("DON_VI_THUC_TAP") || d.role().equals("NGUOI_TIEP_NHAN") || d.role().equals("NGUOI_QUAN_LY_THUC_TAP") || d.role().equals("NGUOI_HUONG_DAN")) && d.internshipUnitId() == null)
            throw bad("Vai trò này cần được gắn phạm vi đơn vị thực tập.");
        if (creating || !blank(d.password())) validatePassword(d.password());
        if (d.facultyId() != null) { CampusUnit u = catalog.listCampusUnits().stream().filter(x -> x.id() == d.facultyId()).findFirst().orElse(null); if (u == null || !u.type().equals("KHOA") || !u.status().equals("HOAT_DONG")) throw bad("Phạm vi khoa không tồn tại hoặc đã ngừng hoạt động."); }
        if (d.internshipUnitId() != null) { ManagedOrganisation u = workflow.listManagedOrganisations().stream().filter(x -> x.id() == d.internshipUnitId()).findFirst().orElse(null); if (u == null || !u.status().equals("HOAT_DONG")) throw bad("Phạm vi đơn vị thực tập không tồn tại hoặc đã ngừng hoạt động."); }
        if (d.facultyId() != null && d.internshipUnitId() != null) throw bad("Một vai trò chỉ được gắn một phạm vi.");
    }
    private void validateStudent(StudentDraft d, boolean creating) throws SQLException {
        if (d == null || blank(d.fullName()) || blank(d.email()) || blank(d.studentCode()) || blank(d.className()) || blank(d.major()) || d.facultyId() <= 0 || d.birthDate() == null)
            throw bad("Thiếu họ tên, email, mã sinh viên, khoa, lớp, ngành hoặc ngày sinh.");
        if (d.studentCode().length() > 30 || d.className().length() > 50 || d.major().length() > 100 || d.fullName().length() > 150 || d.email().length() > 200) throw bad("Thông tin sinh viên vượt quá giới hạn độ dài.");
        if (!d.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) throw bad("Email không đúng định dạng.");
        if (d.birthDate().isAfter(LocalDate.now())) throw bad("Ngày sinh không thể ở tương lai.");
        if (!List.of("DANG_HOC", "BAO_LUU", "THOI_HOC", "DA_TOT_NGHIEP").contains(d.studyStatus())) throw bad("Trạng thái học tập không hợp lệ.");
        if (creating && (blank(d.username()) || d.username().length() > 100)) throw bad("Tên đăng nhập sinh viên không hợp lệ.");
        if (creating || !blank(d.password())) validatePassword(d.password());
        CampusUnit faculty = catalog.listCampusUnits().stream().filter(x -> x.id() == d.facultyId()).findFirst().orElse(null);
        if (faculty == null || !faculty.type().equals("KHOA") || !faculty.status().equals("HOAT_DONG")) throw bad("Khoa không tồn tại hoặc đã ngừng hoạt động.");
    }
    private static void validatePassword(String value) { try { Passwords.validate(value == null ? null : value.toCharArray()); } catch (IllegalArgumentException e) { throw bad(e.getMessage()); } }
    private static void validateUnit(CampusUnitDraft d) {
        if (d == null || blank(d.name()) || !List.of("KHOA", "PHONG_DAO_TAO", "PHONG_CTSV", "HANH_CHINH", "BAN_GIAM_HIEU", "KHAC").contains(d.type())) throw bad("Thông tin đơn vị hoặc loại đơn vị không hợp lệ.");
        if (d.name().length() > 200) throw bad("Tên đơn vị tối đa 200 ký tự.");
        if (d.type().equals("KHOA") && (blank(d.code()) || d.code().length() > 30)) throw bad("Khoa cần mã tối đa 30 ký tự.");
    }
    private static CampusUnitDraft clean(CampusUnitDraft d) { return new CampusUnitDraft(d.code() == null ? null : d.code().trim(), d.name().trim(), d.type()); }
    private static void validateOrganisation(OrganisationDraft d) { if (d == null || blank(d.name()) || blank(d.address()) || blank(d.representative()) || blank(d.phone())) throw bad("Vui lòng nhập tên, địa chỉ, người đại diện và điện thoại đơn vị."); if (d.name().length() > 200 || d.address().length() > 300 || d.representative().length() > 150 || d.phone().length() > 20) throw bad("Thông tin đơn vị thực tập vượt giới hạn độ dài."); }
    private static OrganisationDraft clean(OrganisationDraft d) { return new OrganisationDraft(d.name().trim(), d.address().trim(), d.representative().trim(), d.phone().trim()); }
    private static void validateStudentStatus(String value) { if (!List.of("HOAT_DONG", "BI_KHOA").contains(value)) throw bad("Trạng thái tài khoản không hợp lệ."); }
    private static String status(Status request) { if (request == null || request.status() == null) throw bad("Thiếu trạng thái."); String s = request.status(); if (!List.of("HOAT_DONG", "NGUNG_HOAT_DONG").contains(s)) throw bad("Trạng thái đơn vị chỉ được là đang hoạt động hoặc ngừng hoạt động."); return s; }
    private static AccountDraft clean(AccountDraft d, String status) { return new AccountDraft(d.username().trim(), d.password(), d.fullName().trim(), d.email().trim(), d.role(), d.facultyId(), d.internshipUnitId(), status); }
    private static StudentDraft clean(StudentDraft d) { return new StudentDraft(d.username() == null ? "" : d.username().trim(), d.password(), d.fullName().trim(), d.email().trim(), d.studentCode().trim(), d.facultyId(), d.className().trim(), d.major().trim(), d.birthDate(), d.studyStatus()); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static SocketFailure bad(String message) { return SocketFailure.badRequest(message); }
}
