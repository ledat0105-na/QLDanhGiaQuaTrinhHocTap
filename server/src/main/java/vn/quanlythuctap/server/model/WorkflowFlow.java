package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.time.*;
import java.util.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowPipeline.*;
import vn.quanlythuctap.server.model.WorkflowStore.*;

/** Shared state rules. A role never substitutes for the missing evidence of another role. */
public final class WorkflowFlow {
    private WorkflowFlow() {}
    public static List<Recipient> recipients(WorkflowStore store,String role,Long faculty,Long studentAccount)throws SQLException,BusinessException {
        var result=new ArrayList<Recipient>();
        for(var a:store.listManagedAccounts()) {
            if(!a.status().equals("HOAT_DONG")||!a.role().equals(role))continue;
            if(studentAccount!=null&&a.id()!=studentAccount)continue;
            if(faculty!=null&&!Objects.equals(a.facultyId(),faculty))continue;
            var active=store.byId(a.id());if(active==null||!active.role().equals(role))continue;
            result.add(new Recipient(a.id(),a.fullName(),role,a.facultyId(),a.internshipUnitId()));
        }
        if(result.isEmpty())throw new BusinessException("Chưa có người nhận đang hoạt động với vai trò "+role+" trong phạm vi bàn giao.");
        return List.copyOf(result);
    }
    public static State move(WorkflowStore store,State old,long actor,String action,String role,Long faculty,Long student,String note,String evidence,Map<String,String> changes)throws SQLException,BusinessException {
        return old.transfer(store.activeActor(actor),action,recipients(store,role,faculty,student),note==null?"":note,evidence==null?"":evidence,changes);
    }
    /** Adds the optional, rule-defined due date for the recipient of this hand-off. */
    public static void applyTaskDeadline(Map<String,String> changes,Command command)throws BusinessException {
        applyTaskDeadline(changes,command.data().get("taskDeadline"));
    }
    public static void applyTaskDeadline(Map<String,String> changes,LocalDate value)throws BusinessException {
        applyTaskDeadline(changes,value==null?null:value.toString());
    }
    private static void applyTaskDeadline(Map<String,String> changes,String value)throws BusinessException {
        if(value==null||value.isBlank()){changes.put("taskDeadline","");return;}
        try {LocalDate date=LocalDate.parse(value);if(date.isBefore(LocalDate.now()))throw new IllegalArgumentException();changes.put("taskDeadline",date.toString());}
        catch(Exception e){throw new BusinessException("Hạn xử lý phải là ngày hợp lệ từ hôm nay trở đi.");}
    }
    public static List<StudentSummary> qualified(WorkflowStore store,long faculty)throws SQLException {
        var result=new ArrayList<StudentSummary>();
        for(var student:store.listStudents(faculty)) {
            var state=store.pipeline().read(WorkflowPipeline.student(student.studentId()));
            if(state.yes("transferred")&&state.get("DAO_TAO").equals("DAT")&&state.get("CTSV").equals("DAT"))result.add(student);
        }
        return List.copyOf(result);
    }
    public static void requireQualified(WorkflowStore store,long student)throws SQLException,BusinessException {
        var state=store.pipeline().read(WorkflowPipeline.student(student));
        String creditResult=state.get("creditResult");
        String creditVerified=state.get("creditVerified");
        if("CHUA_NHAP".equals(creditResult))
            throw new BusinessException("Chưa thể nộp hồ sơ: Phòng Đào tạo chưa nhập số tín chỉ tích lũy.");
        if("KHONG_DAT".equals(creditResult))
            throw new BusinessException("Chưa thể nộp hồ sơ: Số tín chỉ tích lũy chưa đạt ngưỡng yêu cầu.");
        if("CAN_KIEM_TRA".equals(creditResult))
            throw new BusinessException("Chưa thể nộp hồ sơ: Hồ sơ tín chỉ đang ở trạng thái cần kiểm tra (chưa xác định ngưỡng áp dụng hoặc dữ liệu chưa hợp lệ).");
        if(!creditResult.isBlank()&&!"DA_XAC_MINH".equals(creditVerified))
            throw new BusinessException("Chưa thể nộp hồ sơ: Kết quả tín chỉ chưa được Phó phòng Đào tạo xác minh.");
        if(!state.yes("transferred")||!state.get("DAO_TAO").equals("DAT")||!state.get("CTSV").equals("DAT"))
            throw new BusinessException("Chưa thể nộp hồ sơ: Nhà trường chưa hoàn tất xét sơ bộ và bàn giao sinh viên đủ điều kiện về Khoa.");
    }
    public static State submitted(WorkflowStore store,long actor,long faculty,String evidence)throws SQLException,BusinessException {
        return move(store,State.empty(),actor,"NOP_HO_SO","GIAO_VU",faculty,null,"Sinh viên nộp hồ sơ đăng ký.",evidence,Map.of("stage","GIAO_VU_VONG_1"));
    }
    public static State verified(WorkflowStore store,State old,long actor,long faculty,long owner,String domain,VerificationDraft verification)throws SQLException,BusinessException {
        if(!Set.of("CHO_XAC_MINH","CHO_PHO_PHONG_DAO_TAO","CHO_PHO_PHONG_CTSV").contains(old.get("stage")))throw new BusinessException("Hồ sơ chưa được Giáo vụ chuyển xác minh.");
        String result=verification.outcome();
        if(!Set.of("DAT","CAN_BO_SUNG","KHONG_DAT","CHO_NGOAI_LE").contains(result))throw new BusinessException("Kết luận xác minh không hợp lệ.");
        var verifier=store.activeActor(actor);boolean deputy=verifier.role().startsWith("PHO_PHONG_");
        if(result.equals("DAT")){if(deputy){if(!old.get(domain).equals("CHO_PHE_DUYET_PHONG"))throw new BusinessException("Nhân viên phải kiểm tra trước Phó phòng duyệt.");}else result="CHO_PHE_DUYET_PHONG";}
        String targetRole="GIAO_VU",phase="CHO_XAC_MINH";Long targetFaculty=faculty,targetStudent=null;
        var changes=new HashMap<String,String>();changes.put(domain,result);changes.put("specialistReviewed","false");changes.put("unitChecklist","false");
        applyTaskDeadline(changes,verification.taskDeadline());
        if(result.equals("CHO_PHE_DUYET_PHONG")){phase=domain.equals("DAO_TAO")?"CHO_PHO_PHONG_DAO_TAO":"CHO_PHO_PHONG_CTSV";targetRole=domain.equals("DAO_TAO")?"PHO_PHONG_DAO_TAO":"PHO_PHONG_CTSV";targetFaculty=null;}
        else if(result.equals("CAN_BO_SUNG")) {
            if(verification.deadline()==null||verification.deadline().isBefore(LocalDate.now()))throw new BusinessException("Cần hạn bổ sung hợp lệ từ hôm nay trở đi.");
            phase="CHO_BO_SUNG";targetRole="SINH_VIEN";targetFaculty=null;targetStudent=owner;changes.put("deadline",verification.deadline().toString());
        } else if(result.equals("KHONG_DAT")) {phase="KHONG_DU_DIEU_KIEN";targetRole="SINH_VIEN";targetFaculty=null;targetStudent=owner;}
        else if(result.equals("CHO_NGOAI_LE")) {phase="CHO_XU_LY_NGOAI_LE";targetRole=domain.equals("DAO_TAO")?"PHO_PHONG_DAO_TAO":"PHO_PHONG_CTSV";targetFaculty=null;changes.put("exceptionDomain",domain);}
        else if((domain.equals("DAO_TAO")?old.get("CTSV"):old.get("DAO_TAO")).equals("DAT"))phase="GIAO_VU_VONG_2";
        else {boolean pending=(domain.equals("DAO_TAO")?old.get("CTSV"):old.get("DAO_TAO")).equals("CHO_PHE_DUYET_PHONG");targetRole=domain.equals("DAO_TAO")?(pending?"PHO_PHONG_CTSV":"NHAN_VIEN_CTSV"):(pending?"PHO_PHONG_DAO_TAO":"NHAN_VIEN_DAO_TAO");phase=pending?(domain.equals("DAO_TAO")?"CHO_PHO_PHONG_CTSV":"CHO_PHO_PHONG_DAO_TAO"):"CHO_XAC_MINH";targetFaculty=null;}
        changes.put("stage",phase);
        return move(store,old,actor,"XAC_MINH_"+domain,targetRole,targetFaculty,targetStudent,verification.reason(),verification.evidence(),changes);
    }
    public static State clerk(WorkflowStore store,State old,long actorId,DossierItem dossier,long faculty,Command command)throws SQLException,BusinessException {
        var actor=store.activeActor(actorId);store.requireFacultyScope(actorId,faculty);validate(command);
        String action=command.action(),targetRole="GIAO_VU";Long targetFaculty=faculty,targetStudent=null;
        var changes=new HashMap<String,String>();
        switch(action) {
            case "KIEM_TRA_VONG_1" -> {
                role(actor,"GIAO_VU");WorkflowPipeline.stage(old,"GIAO_VU_VONG_1");
                checklist(command,"DON_DANG_KY","MINH_CHUNG");
                changes.put("stage","CHO_XAC_MINH");changes.put("DAO_TAO","");changes.put("CTSV","");changes.put("unitChecklist","false");changes.put("specialistReviewed","false");
                targetRole="NHAN_VIEN_DAO_TAO";targetFaculty=null;
            }
            case "KIEM_TRA_VONG_2" -> {
                role(actor,"GIAO_VU");WorkflowPipeline.stage(old,"GIAO_VU_VONG_2");
                if(!old.get("DAO_TAO").equals("DAT")||!old.get("CTSV").equals("DAT"))throw new BusinessException("Phải có đủ hai xác minh độc lập đạt.");
                checklist(command,"DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN");
                if(dossier.organisationId()==null||dossier.advisorAccountId()==null||dossier.position().isBlank()||dossier.description().isBlank())throw new BusinessException("Cần đủ đơn vị, GVHD, vị trí và mô tả công việc để đối chiếu.");
                changes.put("unitChecklist","true");changes.put("stage","CHO_PHO_KHOA");targetRole="PHO_KHOA";
            }
            case "TRA_BO_SUNG" -> {
                role(actor,"GIAO_VU");
                if(!Set.of("GIAO_VU_VONG_1","GIAO_VU_VONG_2","CHO_XAC_MINH").contains(old.get("stage")))throw new BusinessException("Hồ sơ không còn ở bước Giáo vụ kiểm tra.");
                changes.put("stage","CHO_BO_SUNG");changes.put("deadline",deadline(command.deadline()));
                targetRole="SINH_VIEN";targetFaculty=null;targetStudent=dossier.studentAccountId();
            }
            case "DOI_SOAT_LAI" -> {
                role(actor,"GIAO_VU","PHO_KHOA");
                if(!Set.of("GIAO_VU_VONG_2","CHO_XAC_MINH","CHO_PHO_KHOA").contains(old.get("stage")))throw new BusinessException("Chỉ đối soát lại hồ sơ đang kiểm tra hoặc thẩm định.");
                changes.put("stage","GIAO_VU_VONG_1");changes.put("DAO_TAO","");changes.put("CTSV","");changes.put("unitChecklist","false");changes.put("specialistReviewed","false");
            }
            case "XU_LY_NGOAI_LE" -> {
                WorkflowPipeline.stage(old,"CHO_XU_LY_NGOAI_LE");
                role(actor,old.get("exceptionDomain").equals("DAO_TAO")?"PHO_PHONG_DAO_TAO":"PHO_PHONG_CTSV");
                if(!Set.of("KIEM_TRA_LAI","KHONG_DAT").contains(command.result()))throw new BusinessException("Ngoại lệ phải được kiểm tra lại hoặc kết luận không đạt; không bỏ qua điều kiện.");
                if(command.result().equals("KHONG_DAT")){changes.put("stage","KHONG_DU_DIEU_KIEN");targetRole="SINH_VIEN";targetFaculty=null;targetStudent=dossier.studentAccountId();}
                else {changes.put("stage","GIAO_VU_VONG_1");changes.put("DAO_TAO","");changes.put("CTSV","");}
            }
            default -> throw new BusinessException("Thao tác Giáo vụ/ngoại lệ không hợp lệ.");
        }
        applyTaskDeadline(changes,command);
        return move(store,old,actorId,action,targetRole,targetFaculty,targetStudent,command.note(),command.evidence(),changes);
    }
    public static State specialist(WorkflowStore store,State old,long actor,long faculty,String note)throws SQLException,BusinessException {
        WorkflowPipeline.stage(old,"CHO_PHO_KHOA");if(!old.yes("unitChecklist"))throw new BusinessException("Giáo vụ chưa xác nhận checklist đơn vị và hồ sơ vòng 2.");
        return move(store,old,actor,"THAM_DINH_CHUYEN_MON","TRUONG_KHOA",faculty,null,note,"",Map.of("stage","CHO_TRUONG_KHOA","specialistReviewed","true"));
    }
    public static State decided(WorkflowStore store,State old,long actor,long faculty,long student,boolean approve,String reason)throws SQLException,BusinessException {
        WorkflowPipeline.stage(old,"CHO_TRUONG_KHOA");if(!old.yes("specialistReviewed"))throw new BusinessException("Chưa hoàn tất thẩm định chuyên môn.");
        return move(store,old,actor,approve?"PHE_DUYET":"TU_CHOI",approve?"GIAO_VU":"SINH_VIEN",approve?faculty:null,approve?null:student,reason,"",Map.of("stage",approve?"DA_PHE_DUYET":"TU_CHOI"));
    }
    public static State reassign(WorkflowStore store,State old,long actor,long faculty,long advisor)throws SQLException,BusinessException {
        if(!Set.of("GIAO_VU_VONG_1","CHO_XAC_MINH","GIAO_VU_VONG_2","CHO_PHO_KHOA","CHO_TRUONG_KHOA").contains(old.get("stage")))throw new BusinessException("Phân công đã được duyệt; cần đề nghị điều chỉnh qua Khoa.");
        String stage=Set.of("CHO_PHO_KHOA","CHO_TRUONG_KHOA").contains(old.get("stage"))?"GIAO_VU_VONG_2":old.get("stage");
        return move(store,old,actor,"PHAN_CONG_GVHD","GIAO_VU",faculty,null,"Phân công GVHD #"+advisor,"",Map.of("stage",stage,"specialistReviewed","false","unitChecklist","false"));
    }
    public static void role(ManagedAccount actor,String... roles)throws BusinessException {
        if(!List.of(roles).contains(actor.role()))throw new BusinessException("Vai trò hiện tại không được thực hiện bước này.");
    }
    public static void validate(Command command)throws BusinessException {
        if(command==null||command.action()==null||command.note()==null||command.note().isBlank()||command.note().length()>10000)throw new BusinessException("Cần chọn thao tác và nhập căn cứ/lý do tối đa 10.000 ký tự.");
        if(command.evidence()!=null&&command.evidence().length()>20000)throw new BusinessException("Minh chứng vượt giới hạn 20.000 ký tự.");
    }
    public static void checklist(Command command,String... required)throws BusinessException {
        if(command.checklist()==null||!new HashSet<>(command.checklist()).containsAll(List.of(required)))throw new BusinessException("Cần kiểm tra và xác nhận đủ các mục checklist bắt buộc.");
    }
    private static String deadline(String text)throws BusinessException {
        try{var date=LocalDate.parse(text);if(date.isBefore(LocalDate.now()))throw new IllegalArgumentException();return date.toString();}catch(Exception e){throw new BusinessException("Cần hạn bổ sung hợp lệ từ hôm nay trở đi.");}
    }
}
