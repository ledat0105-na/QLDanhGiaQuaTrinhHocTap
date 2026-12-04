package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.util.*;
import static vn.quanlythuctap.server.ApiSmokeSupport.check;

/** Same TCP Socket flow runs against demo or real MySQL, including failed transitions and named recipients. */
public final class WorkflowSlideSmoke {
    private static Map<String,Object> command(String action){return new HashMap<>(Map.of("action",action,"note","Kiểm tra theo tiêu chí và quy chế thực tập.","evidence","Minh chứng và dữ liệu đối chiếu.pdf"));}
    private static Map<String,Object> checklist(String action,String... keys){var body=command(action);body.put("checklist",List.of(keys));return body;}
    public static void main(String[] args)throws Exception {
        String mode=args.length>0?args[0]:"demo";
        try(var api=new ApiSmokeSupport(mode)) {
            String pdt=api.login("demo_pdt"),ctsv=api.login("demo_ctsv"),clerk=api.login("demo_giaovu"),vice=api.login("demo_phokhoa"),head=api.login("demo_truongkhoa"),office=api.login("demo_hanhchinh"),deputy=api.login("demo_phophongpdt"),deputyCtsv=api.login("demo_phophongctsv"),bgh=api.login("demo_bgh"),student=api.login("demo01"),outsider=api.login("demo02"),admin=api.login("demo_admin");
            String unit=api.login(mode.equals("mysql")?"demo_donvi01":"demo_donvi"),manager=api.login(mode.equals("mysql")?"demo_quanlytt01":"demo_quanlytt"),supervisor=api.login(mode.equals("mysql")?"demo_huongdan01":"demo_huongdan"),teacher=api.login("demo_gv");
            assertRolesAndMenus(api,Map.ofEntries(Map.entry(pdt,"NHAN_VIEN_DAO_TAO"),Map.entry(ctsv,"NHAN_VIEN_CTSV"),Map.entry(clerk,"GIAO_VU"),Map.entry(vice,"PHO_KHOA"),Map.entry(head,"TRUONG_KHOA"),Map.entry(office,"HANH_CHINH"),Map.entry(deputy,"PHO_PHONG_DAO_TAO"),Map.entry(deputyCtsv,"PHO_PHONG_CTSV"),Map.entry(bgh,"BAN_GIAM_HIEU"),Map.entry(student,"SINH_VIEN"),Map.entry(unit,"DON_VI_THUC_TAP"),Map.entry(manager,"NGUOI_QUAN_LY_THUC_TAP"),Map.entry(supervisor,"NGUOI_HUONG_DAN"),Map.entry(teacher,"GIANG_VIEN_HUONG_DAN"),Map.entry(admin,"QUAN_TRI")));
            long managerId=api.get("/api/auth/me",manager).path("accountId").asLong(),supervisorId=api.get("/api/auth/me",supervisor).path("accountId").asLong(),teacherId=api.get("/api/auth/me",teacher).path("accountId").asLong();
            var store = api.runtime.workflowStore;
            var candidates=api.get("/api/quy-trinh/so-bo",pdt);JsonNode candidate=null;for(var c:candidates)if(c.path("student").path("username").asText().equals("demo01"))candidate=c;
            check(candidate!=null,"Missing student for preliminary screening.");long studentId=candidate.path("student").path("studentId").asLong(),faculty=candidate.path("student").path("departmentId").asLong();
            String preliminary="/api/quy-trinh/so-bo/"+studentId;
            var proposal=command("DE_XUAT");proposal.put("data",Map.of("taskDeadline",LocalDate.now().plusDays(1).toString()));var proposed=api.post(preliminary,pdt,proposal);check(proposed.path("values").path("taskDeadline").asText().equals(LocalDate.now().plusDays(1).toString()),"Rule-defined hand-off deadline was not recorded.");api.expect("POST",preliminary,pdt,command("BAN_GIAO_KHOA"),400);
            api.expect("POST",preliminary,clerk,command("SO_BO_DAO_TAO"),400);
            String preEvidence=api.upload("/api/minh-chung/sinh-vien/"+studentId,pdt,"HOC_VU");
            var academic=command("SO_BO_DAO_TAO");academic.put("evidence",preEvidence);academic.put("result","DAT");var afterScreen=api.post(preliminary,pdt,academic);check(afterScreen.path("values").path("taskDeadline").asText().isEmpty(),"Previous hand-off deadline was not cleared on transfer.");api.post(preliminary,deputy,academic);var studentAffairs=command("SO_BO_CTSV");studentAffairs.put("evidence",preEvidence);studentAffairs.put("result","DAT");api.post(preliminary,ctsv,studentAffairs);api.post(preliminary,api.login("demo_phophongctsv"),studentAffairs);
            var transfer=api.post(preliminary,pdt,command("BAN_GIAO_KHOA"));check(transfer.path("transfers").get(transfer.path("transfers").size()-1).path("recipients").get(0).path("role").asText().equals("GIAO_VU"),"Preliminary list was not assigned to a named faculty clerk.");
            var today=LocalDate.now();var now=LocalDateTime.now();
            var roundBody=Map.of("departmentId",faculty,"name","Slide smoke "+System.nanoTime(),"semester","HK1","schoolYear","2026-2027","startDate",today.toString(),"endDate",today.plusMonths(3).toString(),"opensAt",now.minusDays(1).toString(),"closesAt",now.plusDays(10).toString(),"reportAt",now.plusMonths(3).toString(),"proposal","Danh sách Nhà trường đã xét sơ bộ và bàn giao.");
            api.expect("POST","/api/rounds",pdt,roundBody,403);long round=api.post("/api/rounds",clerk,roundBody).path("id").asLong();
            api.post("/api/quy-trinh/dot/"+round+"/ke-hoach",vice,command("THAM_DINH_KE_HOACH"));
            for(String status:List.of("CHO_PHE_DUYET","DA_PHE_DUYET","MO_DANG_KY"))api.put("/api/rounds/"+round+"/status",status.equals("DA_PHE_DUYET")?head:clerk,Map.of("status",status));
            var catalog = api.runtime.academicCatalogStore;
            var unrelatedFaculty=catalog.createFaculty(new vn.quanlythuctap.server.model.AcademicCatalogStore.FacultyDraft("AUD"+UUID.randomUUID().toString().replace("-","").substring(0,10),"Khoa kiểm tra phạm vi"));
            String unrelatedClerkName="audit_clerk_"+System.nanoTime();
            store.createManagedAccount(new vn.quanlythuctap.server.model.WorkflowStore.AccountDraft(unrelatedClerkName,"Demo@12345","Giáo vụ Khoa khác","audit-clerk@example.invalid","GIAO_VU",unrelatedFaculty.id(),null,"HOAT_DONG"));
            String unrelatedClerk=api.login(unrelatedClerkName);
            api.expect("PUT","/api/rounds/"+round+"/status",unrelatedClerk,Map.of("status","DONG_DANG_KY"),400);
            api.post("/api/dossiers",student,Map.of("roundId",round,"organisationId",1,"position","Thực tập phần mềm","description","Công việc và minh chứng đăng ký."));
            long dossier=0;for(var d:api.get("/api/dossiers",student))if(d.path("roundId").asLong()==round)dossier=d.path("id").asLong();check(dossier>0,"New dossier was not found.");
            String dossierEvidence=api.upload("/api/minh-chung/ho-so/"+dossier,pdt,"HOC_VU");
            String path="/api/quy-trinh/ho-so/"+dossier,verify="/api/dossiers/"+dossier+"/verification";
            api.post("/api/dossiers/"+dossier+"/advisor",clerk,Map.of("advisorAccountId",teacherId));
            api.expect("POST",verify,clerk,Map.of("passed",true,"evidence",dossierEvidence),403);
            api.expect("POST",verify,pdt,Map.of("passed",true,"evidence",dossierEvidence),400);
            api.post(path,clerk,checklist("KIEM_TRA_VONG_1","DON_DANG_KY","MINH_CHUNG"));
            api.post(verify,pdt,Map.of("passed",false,"result","CHO_NGOAI_LE","reason","Cần đối soát học vụ","evidence",dossierEvidence));
            var exception=command("XU_LY_NGOAI_LE");exception.put("result","KIEM_TRA_LAI");api.expect("POST",path,clerk,exception,400);api.post(path,deputy,exception);
            api.post(path,clerk,checklist("KIEM_TRA_VONG_1","DON_DANG_KY","MINH_CHUNG"));
            api.post(verify,pdt,Map.of("passed",false,"result","CAN_BO_SUNG","reason","Thiếu bảng điểm mới","evidence",dossierEvidence,"deadline",today.plusDays(2).toString()));
            api.expect("PUT","/api/dossiers/"+dossier+"/supplement",outsider,Map.of("position","Thực tập","description","Sai chủ hồ sơ","evidence","Tệp.pdf"),400);
            api.put("/api/dossiers/"+dossier+"/supplement",student,Map.of("position","Thực tập phần mềm","description","Công việc đã bổ sung đầy đủ","evidence",dossierEvidence));
            api.post(path,clerk,checklist("KIEM_TRA_VONG_1","DON_DANG_KY","MINH_CHUNG"));
            api.post(verify,pdt,Map.of("passed",true,"result","DAT","reason","Học vụ đạt","evidence",dossierEvidence));api.post(verify,deputy,Map.of("passed",true,"result","DAT","reason","Duyệt xác nhận học vụ","evidence",dossierEvidence));api.post(verify,ctsv,Map.of("passed",true,"result","DAT","reason","CTSV đạt","evidence",dossierEvidence));api.post(verify,api.login("demo_phophongctsv"),Map.of("passed",true,"result","DAT","reason","Duyệt xác nhận CTSV","evidence",dossierEvidence));
            api.expect("POST","/api/dossiers/"+dossier+"/faculty-review",vice,Map.of("comment","Thẩm định sớm"),400);
            api.expect("POST",path,clerk,checklist("KIEM_TRA_VONG_2","DON_VI"),400);
            api.post(path,clerk,checklist("KIEM_TRA_VONG_2","DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN"));
            api.post("/api/dossiers/"+dossier+"/faculty-review",vice,Map.of("comment","Phù hợp chuyên môn và khối lượng công việc."));
            String replacementName="audit_teacher_"+System.nanoTime();
            var replacement=store.createManagedAccount(new vn.quanlythuctap.server.model.WorkflowStore.AccountDraft(replacementName,"Demo@12345","GVHD thay thế","audit-teacher@example.invalid","GIANG_VIEN_HUONG_DAN",faculty,null,"HOAT_DONG"));
            String replacementTeacher=api.login(replacementName);
            api.post("/api/dossiers/"+dossier+"/advisor",clerk,Map.of("advisorAccountId",replacement.id()));
            api.expect("POST","/api/dossiers/"+dossier+"/decision",head,Map.of("approve",true,"reason","Duyệt không được dùng thẩm định cũ."),400);
            api.post(path,clerk,checklist("KIEM_TRA_VONG_2","DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN"));
            api.post("/api/dossiers/"+dossier+"/faculty-review",vice,Map.of("comment","Thẩm định lại sau khi đổi GVHD."));
            api.post("/api/dossiers/"+dossier+"/decision",head,Map.of("approve",true,"reason","Cho phép đi thực tập."));
            teacher=replacementTeacher;
            String documents="/api/van-ban/ho-so/"+dossier;
            var paper=api.post(documents,clerk,Map.of("type","GIAY_GIOI_THIEU","title","Giấy giới thiệu","content","Giới thiệu sinh viên theo hồ sơ đã phê duyệt.","recipient","Đơn vị thực tập 01"));
            int letterRevision=paper.path("revision").asInt();
            api.post(documents+"/thao-tac",clerk,Map.of("type","GIAY_GIOI_THIEU","revision",letterRevision,"action","SUBMIT"));
            api.post(documents+"/thao-tac",head,Map.of("type","GIAY_GIOI_THIEU","revision",letterRevision,"action","SIGN"));
            for(String action:List.of("CHECK_ADMIN","STAMP","ISSUE"))api.post(documents+"/thao-tac",office,Map.of("type","GIAY_GIOI_THIEU","revision",letterRevision,"action",action,"detail","THAM_QUYEN,THE_THUC,SO_VAN_BAN,PHU_LUC,DANH_SACH,HIEU_LUC"));
            api.expect("POST","/api/dossiers/"+dossier+"/intake",pdt,null,403);api.post("/api/dossiers/"+dossier+"/intake",clerk,null);
            api.post("/api/dossiers/"+dossier+"/unit-decision",unit,Map.of("accepted",true,"reason","Đơn vị đồng ý tiếp nhận.","managerAccountId",managerId,"instructorAccountId",supervisorId,"startDate",today.toString(),"endDate",today.plusMonths(2).toString(),"location","Bộ phận kỹ thuật","rules","Nội quy an toàn và chuyên cần."));
            var outline=api.post(documents,student,Map.of("type","DE_CUONG","title","Đề cương thực tập","objectives","Rèn luyện kỹ năng","content","Thực hiện nhiệm vụ và báo cáo.","expectedResults","Sản phẩm và báo cáo hoàn chỉnh."));int outlineRevision=outline.path("revision").asInt();
            api.post(documents+"/thao-tac",student,Map.of("type","DE_CUONG","revision",outlineRevision,"action","SUBMIT"));for(String token:List.of(student,ctsv,supervisor))api.post(documents+"/thao-tac",token,Map.of("type","DE_CUONG","revision",outlineRevision,"action","SIGN"));
            api.expect("POST",documents+"/thao-tac",teacher,Map.of("type","DE_CUONG","revision",outlineRevision,"action","SIGN"),400);
            String tracking="/api/tracking/dossiers/"+dossier;
            var criteriaBody=new ArrayList<Map<String,Object>>();for(int i=1;i<=4;i++)criteriaBody.add(Map.of("name","Tiêu chí "+i,"maxScore",10,"weight",i*10,"order",i));
            var criteria=api.post("/api/tracking/rounds/"+round+"/criteria",clerk,Map.of("criteria",criteriaBody));
            var schedule=new HashMap<String,Object>(Map.of("startDate",today.toString(),"endDate",today.plusDays(5).toString(),"task","Thực hiện công việc","expectedDeliverable","Sản phẩm kiểm thử","status","DANG_THUC_HIEN"));long scheduleId=api.post(tracking+"/schedules",manager,schedule).path("id").asLong();
            long logId=api.post(tracking+"/logs",student,Map.of("scheduleId",scheduleId,"date",today.toString(),"content","Cài đặt sản phẩm","result","Sản phẩm đạt yêu cầu","evidence","Minh chứng công việc.pdf")).path("id").asLong();api.post("/api/tracking/logs/"+logId+"/confirm",supervisor,Map.of("attendanceStatus","CO_MAT","comment","Đã kiểm tra công việc."));
            var scores=new ArrayList<Map<String,Object>>();int[] points={8,7,6,9};for(int i=0;i<4;i++)scores.add(Map.of("criterionId",criteria.get(i).path("id").asLong(),"score",points[i],"comment","Nhận xét theo tiêu chí"));
            api.post(tracking+"/evaluations/comment",supervisor,Map.of("generalComment","Thái độ tốt, chuyên cần, chủ động.","submit",true));api.post(tracking+"/evaluations/score",supervisor,Map.of("generalComment","Đạt chuyên môn.","submit",true,"scores",scores));
            String unitEvidence=api.upload("/api/minh-chung/ho-so/"+dossier,unit,"XAC_NHAN_DON_VI"),reportEvidence=api.upload("/api/minh-chung/ho-so/"+dossier,student,"BAO_CAO");
            api.expect("POST",tracking+"/result/unit-confirm",unit,Map.of("note",unitEvidence),400);schedule.put("status","HOAN_THANH");api.put("/api/tracking/schedules/"+scheduleId,manager,schedule);
            var summary=command("TONG_HOP_DON_VI");summary.put("evidence",unitEvidence);api.post(path+"/dieu-chinh",manager,summary);
            String unrelatedManagerName="audit_manager_"+System.nanoTime();
            store.createManagedAccount(new vn.quanlythuctap.server.model.WorkflowStore.AccountDraft(unrelatedManagerName,"Demo@12345","Quản lý chưa được phân công","audit-manager@example.invalid","NGUOI_QUAN_LY_THUC_TAP",null,1L,"HOAT_DONG"));
            String unrelatedManager=api.login(unrelatedManagerName);
            api.expect("POST",tracking+"/result/unit-confirm",unrelatedManager,Map.of("note",unitEvidence),403);
            api.post(tracking+"/result/unit-confirm",unit,Map.of("note",unitEvidence));
            api.expect("POST",tracking+"/result/faculty-review",vice,Map.of("comment","Chưa có checklist Giáo vụ"),400);
            var finalChecks=checklist("GIAO_VU_KIEM_TRA_CUOI_KY","BAO_CAO","NHAT_KY","PHIEU_NHAN_XET","PHIEU_DIEM","XAC_NHAN_DON_VI","DE_CUONG");api.expect("POST",path+"/kiem-tra-cuoi-ky",clerk,finalChecks,400);
            try { api.upload("/api/minh-chung/ho-so/"+dossier,student,"PHU_LUC"); throw new IllegalStateException("Non-BAO_CAO upload after unit-confirm must be rejected."); } catch (AssertionError expected) { if (!expected.getMessage().contains("(400)")) throw expected; }
            String postConfirmReport=api.upload("/api/minh-chung/ho-so/"+dossier,student,"BAO_CAO");
            check(postConfirmReport.startsWith("asset:"),"BUG-01 regression: student must be allowed to upload BAO_CAO after unit-confirm.");
            var reportCommand=command("NOP_BAO_CAO_CUOI_KY");reportCommand.put("evidence",postConfirmReport);api.post(path+"/bao-cao",student,reportCommand);api.post(path+"/kiem-tra-cuoi-ky",clerk,finalChecks);
            try { api.upload("/api/minh-chung/ho-so/"+dossier,student,"BAO_CAO"); throw new IllegalStateException("Upload BAO_CAO after final checklist must be rejected."); } catch (AssertionError expected) { if (!expected.getMessage().contains("(400)")) throw expected; }
            api.post(tracking+"/result/unit-confirm",unit,Map.of("note",unitEvidence));
            api.expect("POST",documents,student,Map.of("type","DE_CUONG","title","Bản sửa sau checklist","objectives","Không hợp lệ","content","Chưa được kiểm tra lại","expectedResults","Bản nháp"),400);
            api.expect("POST",tracking+"/result/faculty-review",vice,Map.of("comment","Không được dùng checklist cũ"),400);api.post(path+"/kiem-tra-cuoi-ky",clerk,finalChecks);
            api.post(tracking+"/result/faculty-review",vice,Map.of("comment","Đủ hồ sơ và phù hợp chuyên môn."));api.post(tracking+"/result/faculty-approve",head,Map.of("approve",true,"reason","Công nhận kết quả thực tập."));api.post(tracking+"/result/academic-record",pdt,Map.of("note","Ghi nhận chính thức."));
            var report=api.get("/api/quy-trinh/dieu-hanh?roundId="+round,bgh);check(report.path("completed").asInt()==1,"BGH report did not include the completed dossier.");
            var results=api.get("/api/me/ket-qua",student);boolean found=false;for(var r:results)if(r.path("roundName").asText().equals(roundBody.get("name"))){found=true;check(r.path("score").decimalValue().compareTo(new java.math.BigDecimal("7.60"))==0,"Wrong official grade.");}check(found,"Official result did not reach student lookup.");
            var cases=api.get("/api/quy-trinh/ho-so",bgh);for(var c:cases)if(c.path("dossier").path("id").asLong()==dossier)for(var event:c.path("process").path("transfers"))check(!event.path("recipients").isEmpty(),"A hand-off had no named recipient.");
            check(api.get("/api/quy-trinh/dieu-hanh?roundId="+round+"&facultyId=999999",bgh).path("tracking").path("items").isEmpty(),"Filtered dashboard leaked tracking alerts.");
            var otherRound=new HashMap<String,Object>(roundBody);otherRound.put("departmentId",999999L);api.expect("POST","/api/rounds",clerk,otherRound,400);
            var terminal=vn.quanlythuctap.server.model.WorkflowFlow.verified(store,new vn.quanlythuctap.server.model.WorkflowPipeline.State(Map.of("stage","CHO_XAC_MINH"),List.of()),api.get("/api/auth/me",pdt).path("accountId").asLong(),faculty,api.get("/api/auth/me",student).path("accountId").asLong(),"DAO_TAO",new vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft(false,"Không đạt tiêu chí","Minh chứng", "KHONG_DAT",null));
            check(terminal.get("stage").equals("KHONG_DU_DIEU_KIEN"),"Not-qualified outcome was lost.");
            check(api.get(documents+"/GIAY_GIOI_THIEU/1/export",student).path("dossierId").asLong()==dossier,"Document export or access check failed.");
            System.out.println("PASS SLIDE "+mode+": F1 prerequisite, two clerk rounds, four verification outcomes, exception/supplement loop, scoped authority, unit checklist, final checklist invalidation, named hand-offs, BGH and official student result.");
        }
    }
    private static void assertRolesAndMenus(ApiSmokeSupport api,Map<String,String> actors)throws Exception {
        for(var actor:actors.entrySet()){
            var profile=api.get("/api/auth/me",actor.getKey());check(profile.path("role").asText().equals(actor.getValue()),"Sai role trong phiên đăng nhập: "+actor.getValue());
            var menu=new HashSet<String>();for(var item:profile.path("menu"))menu.add(item.path("id").asText());
            check(!menu.isEmpty(),"Menu trống cho role "+actor.getValue());
            if(actor.getValue().equals("GIAO_VU"))check(!menu.contains("grade-review")&&!menu.contains("grade-stats")&&!menu.contains("eligibility"),"Giáo vụ bị cấp nhầm quyền PĐT.");
            if(actor.getValue().equals("HANH_CHINH"))check(menu.contains("documents")&&!menu.contains("workflow-process"),"Menu Hành chính sai quyền.");
            if(actor.getValue().equals("BAN_GIAM_HIEU"))check(menu.contains("executive")&&!menu.contains("tracking"),"Menu BGH thiếu điều hành hoặc có menu ngoài vai trò.");
            if(actor.getValue().equals("QUAN_TRI"))check(menu.contains("accounts")&&menu.contains("workflow-process"),"Menu quản trị thiếu quản lý tài khoản/quy trình.");
            if(actor.getValue().equals("SINH_VIEN"))check(menu.contains("results")&&menu.contains("my-dossiers"),"Menu sinh viên thiếu tra cứu kết quả/hồ sơ.");
        }
    }
}
