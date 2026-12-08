package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore.*;
import vn.quanlythuctap.server.model.Passwords;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.*;

/** Role-checked endpoints for the HV-01, HV-02 and HV-03 administration screens. */
@RestController
@RequestMapping("/api/hoc-vu")
public final class AcademicManagementController {
    private static final String[] EDITORS={"NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","QUAN_TRI"};
    private static final String[] ROLES={"SINH_VIEN","GIAO_VU","PHO_KHOA","TRUONG_KHOA","NHAN_VIEN_DAO_TAO",
            "PHO_PHONG_DAO_TAO","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","HANH_CHINH","BAN_GIAM_HIEU",
            "GIANG_VIEN_HUONG_DAN","DON_VI_THUC_TAP","NGUOI_TIEP_NHAN","NGUOI_QUAN_LY_THUC_TAP","NGUOI_HUONG_DAN","QUAN_TRI"};

    private final WorkflowStore workflow;
    private final AcademicCatalogStore catalog;
    private final InternshipController sessions;

    public AcademicManagementController(WorkflowStore workflow,AcademicCatalogStore catalog,InternshipController sessions){
        this.workflow=workflow;this.catalog=catalog;this.sessions=sessions;
    }

    @GetMapping("/don-vi")
    public List<CampusUnit> units(@RequestHeader(value="Authorization",required=false) String authorization)
            throws RemoteException,SQLException {requireEditor(current(authorization));return catalog.listCampusUnits();}

    @PostMapping("/don-vi")
    public CampusUnit createUnit(@RequestHeader(value="Authorization",required=false) String authorization,
                                 @RequestBody CampusUnitDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        requireEditor(current(authorization));validateUnit(draft);return catalog.createCampusUnit(clean(draft));
    }

    @PutMapping("/don-vi/{id}")
    public CampusUnit updateUnit(@RequestHeader(value="Authorization",required=false) String authorization,
                                 @PathVariable long id,@RequestBody CampusUnitDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        requireEditor(current(authorization));validateUnit(draft);return catalog.updateCampusUnit(id,clean(draft));
    }

    @PutMapping("/don-vi/{id}/status")
    public CampusUnit unitStatus(@RequestHeader(value="Authorization",required=false) String authorization,
                                 @PathVariable long id,@RequestBody Status status)
            throws RemoteException,SQLException,BusinessException {
        requireEditor(current(authorization));return catalog.changeCampusUnitStatus(id,status(status));
    }

    @GetMapping("/don-vi-thuc-tap")
    public List<ManagedOrganisation> organisations(@RequestHeader(value="Authorization",required=false) String authorization)
            throws RemoteException,SQLException {requireEditor(current(authorization));return workflow.listManagedOrganisations();}

    @PostMapping("/don-vi-thuc-tap")
    public ManagedOrganisation createOrganisation(@RequestHeader(value="Authorization",required=false) String authorization,
                                                   @RequestBody OrganisationDraft draft)
            throws RemoteException,SQLException,ConflictException {
        requireEditor(current(authorization));validateOrganisation(draft);return workflow.createManagedOrganisation(clean(draft));
    }

    @PutMapping("/don-vi-thuc-tap/{id}")
    public ManagedOrganisation updateOrganisation(@RequestHeader(value="Authorization",required=false) String authorization,
                                                   @PathVariable long id,@RequestBody OrganisationDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        requireEditor(current(authorization));validateOrganisation(draft);return workflow.updateManagedOrganisation(id,clean(draft));
    }

    @PutMapping("/don-vi-thuc-tap/{id}/status")
    public ManagedOrganisation organisationStatus(@RequestHeader(value="Authorization",required=false) String authorization,
                                                   @PathVariable long id,@RequestBody Status status)
            throws RemoteException,SQLException,BusinessException {
        requireEditor(current(authorization));return workflow.changeManagedOrganisationStatus(id,status(status));
    }

    @GetMapping("/tai-khoan")
    public List<ManagedAccount> accounts(@RequestHeader(value="Authorization",required=false) String authorization)
            throws RemoteException,SQLException {requireAdmin(current(authorization));return workflow.listManagedAccounts();}

    @PostMapping("/tai-khoan")
    public ManagedAccount createAccount(@RequestHeader(value="Authorization",required=false) String authorization,
                                        @RequestBody AccountDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        requireAdmin(current(authorization));validateAccount(draft,true);return workflow.createManagedAccount(clean(draft,"HOAT_DONG"));
    }

    @PutMapping("/tai-khoan/{id}")
    public ManagedAccount updateAccount(@RequestHeader(value="Authorization",required=false) String authorization,
                                        @PathVariable long id,@RequestBody AccountDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        Session actor=current(authorization);requireAdmin(actor);validateAccount(draft,false);
        validateStudentStatus(draft.status());
        String status=draft.status();
        if(actor.accountId()==id&&status.equals("BI_KHOA"))throw bad("Không thể tự khóa tài khoản đang đăng nhập.");
        return workflow.updateManagedAccount(id,clean(draft,status));
    }

    @GetMapping("/sinh-vien")
    public List<StudentProfile> students(@RequestHeader(value="Authorization",required=false) String authorization,
                                         @RequestParam(required=false) String q,@RequestParam(required=false) Long facultyId)
            throws RemoteException,SQLException,BusinessException {
        var actor=current(authorization);requireEditor(actor);long faculty=workflow.scopedFaculty(actor.accountId(),facultyId==null?0:facultyId);
        return workflow.listStudentProfiles(q,faculty<=0?null:faculty);
    }

    @PostMapping("/sinh-vien")
    public StudentProfile createStudent(@RequestHeader(value="Authorization",required=false) String authorization,
                                        @RequestBody StudentDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        var actor=current(authorization);requireEditor(actor);validateStudent(draft,true);workflow.requireFacultyScope(actor.accountId(),draft.facultyId());return workflow.createStudentProfile(clean(draft));
    }

    @PutMapping("/sinh-vien/{id}")
    public StudentProfile updateStudent(@RequestHeader(value="Authorization",required=false) String authorization,
                                        @PathVariable long id,@RequestBody StudentDraft draft)
            throws RemoteException,SQLException,BusinessException,ConflictException {
        var actor=current(authorization);requireEditor(actor);validateStudent(draft,false);var old=workflow.listStudentProfiles("",null).stream().filter(s->s.id()==id).findFirst().orElseThrow(()->bad("Không tìm thấy sinh viên."));workflow.requireFacultyScope(actor.accountId(),old.facultyId());workflow.requireFacultyScope(actor.accountId(),draft.facultyId());return workflow.updateStudentProfile(id,clean(draft));
    }

    public record Status(String status) {}

    private Session current(String header)throws RemoteException {
        try{return sessions.currentSession(AuthApiController.token(header));}
        catch(BusinessException e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,e.getMessage());}
    }
    private static void requireEditor(Session session){for(String role:EDITORS)if(role.equals(session.role()))return;throw forbidden();}
    private static void requireAdmin(Session session){if(!session.role().equals("QUAN_TRI"))throw forbidden();}
    private static ResponseStatusException forbidden(){return new ResponseStatusException(HttpStatus.FORBIDDEN,"Vai trò hiện tại không được phép quản lý dữ liệu học vụ.");}

    private void validateAccount(AccountDraft d,boolean creating)throws SQLException {
        if(d==null||blank(d.username())||blank(d.fullName())||blank(d.email())||blank(d.role()))throw bad("Thiếu tên đăng nhập, họ tên, email hoặc vai trò.");
        if(d.username().length()>100||d.fullName().length()>150||d.email().length()>200)throw bad("Độ dài tên đăng nhập, họ tên hoặc email vượt giới hạn.");
        if(!d.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw bad("Email không đúng định dạng.");
        if(!List.of(ROLES).contains(d.role()))throw bad("Vai trò không hợp lệ.");
        if((d.role().equals("SINH_VIEN")||d.role().equals("TRUONG_KHOA")||d.role().equals("PHO_KHOA")||d.role().equals("GIAO_VU"))&&d.facultyId()==null)
            throw bad("Vai trò này cần được gắn phạm vi Khoa.");
        if((d.role().equals("DON_VI_THUC_TAP")||d.role().equals("NGUOI_TIEP_NHAN")||d.role().equals("NGUOI_QUAN_LY_THUC_TAP")||d.role().equals("NGUOI_HUONG_DAN"))&&d.internshipUnitId()==null)
            throw bad("Vai trò này cần được gắn phạm vi đơn vị thực tập.");
        if(creating||!blank(d.password()))validatePassword(d.password());
        if(d.facultyId()!=null){CampusUnit u=catalog.listCampusUnits().stream().filter(x->x.id()==d.facultyId()).findFirst().orElse(null);if(u==null||!u.type().equals("KHOA")||!u.status().equals("HOAT_DONG"))throw bad("Phạm vi khoa không tồn tại hoặc đã ngừng hoạt động.");}
        if(d.internshipUnitId()!=null){ManagedOrganisation u=workflow.listManagedOrganisations().stream().filter(x->x.id()==d.internshipUnitId()).findFirst().orElse(null);if(u==null||!u.status().equals("HOAT_DONG"))throw bad("Phạm vi đơn vị thực tập không tồn tại hoặc đã ngừng hoạt động.");}
        if(d.facultyId()!=null&&d.internshipUnitId()!=null)throw bad("Một vai trò chỉ được gắn một phạm vi.");
    }
    private void validateStudent(StudentDraft d,boolean creating)throws SQLException {
        if(d==null||blank(d.fullName())||blank(d.email())||blank(d.studentCode())||blank(d.className())||blank(d.major())||d.facultyId()<=0||d.birthDate()==null)
            throw bad("Thiếu họ tên, email, mã sinh viên, khoa, lớp, ngành hoặc ngày sinh.");
        if(d.studentCode().length()>30||d.className().length()>50||d.major().length()>100||d.fullName().length()>150||d.email().length()>200)throw bad("Thông tin sinh viên vượt quá giới hạn độ dài.");
        if(!d.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw bad("Email không đúng định dạng.");
        if(d.birthDate().isAfter(LocalDate.now()))throw bad("Ngày sinh không thể ở tương lai.");
        if(!List.of("DANG_HOC","BAO_LUU","THOI_HOC","DA_TOT_NGHIEP").contains(d.studyStatus()))throw bad("Trạng thái học tập không hợp lệ.");
        if(creating&&(blank(d.username())||d.username().length()>100))throw bad("Tên đăng nhập sinh viên không hợp lệ.");
        if(creating||!blank(d.password()))validatePassword(d.password());
        CampusUnit faculty=catalog.listCampusUnits().stream().filter(x->x.id()==d.facultyId()).findFirst().orElse(null);
        if(faculty==null||!faculty.type().equals("KHOA")||!faculty.status().equals("HOAT_DONG"))throw bad("Khoa không tồn tại hoặc đã ngừng hoạt động.");
    }
    private static void validatePassword(String value){try{Passwords.validate(value==null?null:value.toCharArray());}catch(IllegalArgumentException e){throw bad(e.getMessage());}}
    private static void validateUnit(CampusUnitDraft d){
        if(d==null||blank(d.name())||!List.of("KHOA","PHONG_DAO_TAO","PHONG_CTSV","HANH_CHINH","BAN_GIAM_HIEU","KHAC").contains(d.type()))throw bad("Thông tin đơn vị hoặc loại đơn vị không hợp lệ.");
        if(d.name().length()>200)throw bad("Tên đơn vị tối đa 200 ký tự.");
        if(d.type().equals("KHOA")&&(blank(d.code())||d.code().length()>30))throw bad("Khoa cần mã tối đa 30 ký tự.");
    }
    private static CampusUnitDraft clean(CampusUnitDraft d){return new CampusUnitDraft(d.code()==null?null:d.code().trim(),d.name().trim(),d.type());}
    private static void validateOrganisation(OrganisationDraft d){if(d==null||blank(d.name())||blank(d.address())||blank(d.representative())||blank(d.phone()))throw bad("Vui lòng nhập tên, địa chỉ, người đại diện và điện thoại đơn vị.");if(d.name().length()>200||d.address().length()>300||d.representative().length()>150||d.phone().length()>20)throw bad("Thông tin đơn vị thực tập vượt giới hạn độ dài.");}
    private static OrganisationDraft clean(OrganisationDraft d){return new OrganisationDraft(d.name().trim(),d.address().trim(),d.representative().trim(),d.phone().trim());}
    private static void validateStudentStatus(String value){if(!List.of("HOAT_DONG","BI_KHOA").contains(value))throw bad("Trạng thái tài khoản không hợp lệ.");}
    private static String status(Status request){if(request==null||request.status()==null)throw bad("Thiếu trạng thái.");String s=request.status();if(!List.of("HOAT_DONG","NGUNG_HOAT_DONG").contains(s))throw bad("Trạng thái đơn vị chỉ được là đang hoạt động hoặc ngừng hoạt động.");return s;}
    private static AccountDraft clean(AccountDraft d,String status){return new AccountDraft(d.username().trim(),d.password(),d.fullName().trim(),d.email().trim(),d.role(),d.facultyId(),d.internshipUnitId(),status);}
    private static StudentDraft clean(StudentDraft d){return new StudentDraft(d.username()==null?"":d.username().trim(),d.password(),d.fullName().trim(),d.email().trim(),d.studentCode().trim(),d.facultyId(),d.className().trim(),d.major().trim(),d.birthDate(),d.studyStatus());}
    private static boolean blank(String s){return s==null||s.isBlank();}
    private static ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
