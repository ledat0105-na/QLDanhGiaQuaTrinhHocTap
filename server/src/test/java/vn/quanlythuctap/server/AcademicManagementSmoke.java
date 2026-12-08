package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/** CRUD, scope, RBAC and validation smoke coverage for the academic administration APIs. */
public final class AcademicManagementSmoke {
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final HttpClient HTTP=HttpClient.newHttpClient();
    private static int assertions;
    public static void main(String[] args)throws Exception{
        int registry=freePort(),service=freePort();while(service==registry)service=freePort();
        try(ConfigurableApplicationContext context=new SpringApplicationBuilder(ThucTapApplication.class)
                .run("--server.port=0","--internship.mode=demo","--internship.registry-port="+registry,"--internship.service-port="+service)){
            String base="http://127.0.0.1:"+((ServletWebServerApplicationContext)context).getWebServer().getPort();
            String admin=login(base,"demo_admin"),pdt=login(base,"demo_pdt"),student=login(base,"demo01");
            check(call("GET",base+"/api/hoc-vu/don-vi",null,null).statusCode()==401,"Unit management must require login.");
            check(call("GET",base+"/api/hoc-vu/don-vi",student,null).statusCode()==403,"Student may not administer units.");
            check(call("GET",base+"/api/hoc-vu/tai-khoan",pdt,null).statusCode()==403,"PDT may not manage accounts.");
            check(body(call("GET",base+"/api/hoc-vu/don-vi",pdt,null),200).size()>=5,"Campus unit catalog missing seeded units.");
            check(body(call("GET",base+"/api/hoc-vu/tai-khoan",admin,null),200).size()>=17,"Account list missing seeded accounts.");

            String suffix=Long.toString(System.nanoTime());
            JsonNode unit=body(call("POST",base+"/api/hoc-vu/don-vi",pdt,Map.of("type","KHOA","code","SMK"+suffix.substring(suffix.length()-5),"name","Khoa kiểm thử")),200);
            long unitId=unit.path("id").asLong();check(unitId>0,"Create faculty returned no ID.");
            body(call("PUT",base+"/api/hoc-vu/don-vi/"+unitId,pdt,Map.of("type","KHOA","code",unit.path("code").asText(),"name","Khoa đã sửa")),200);
            body(call("PUT",base+"/api/hoc-vu/don-vi/"+unitId+"/status",pdt,Map.of("status","NGUNG_HOAT_DONG")),200);

            JsonNode organisation=body(call("POST",base+"/api/hoc-vu/don-vi-thuc-tap",pdt,Map.of("name","Công ty kiểm thử "+suffix,
                    "address","Địa chỉ kiểm thử","representative","Người đại diện","phone","0900000000")),200);
            long orgId=organisation.path("id").asLong();check(orgId>0,"Create internship unit returned no ID.");
            body(call("PUT",base+"/api/hoc-vu/don-vi-thuc-tap/"+orgId+"/status",pdt,Map.of("status","NGUNG_HOAT_DONG")),200);

            JsonNode account=body(call("POST",base+"/api/hoc-vu/tai-khoan",admin,Map.of("username","hv"+suffix,"password","Demo@12345",
                    "fullName","Tài khoản kiểm thử","email","hv"+suffix+"@example.edu.vn","role","GIANG_VIEN_HUONG_DAN",
                    "facultyId",1,"status","HOAT_DONG")),200);
            long accountId=account.path("id").asLong();check(account.path("facultyId").asLong()==1,"Account lost faculty scope.");
            String createdAccountToken=login(base,"hv"+suffix);
            check(body(call("GET",base+"/api/auth/me",createdAccountToken,null),200).path("role").asText().equals("GIANG_VIEN_HUONG_DAN"),"New account role could not authenticate.");
            body(call("PUT",base+"/api/hoc-vu/tai-khoan/"+accountId,admin,Map.of("username","hv"+suffix,"password","",
                    "fullName","Tài khoản đã sửa","email","hv"+suffix+"@example.edu.vn","role","GIANG_VIEN_HUONG_DAN",
                    "facultyId",1,"status","BI_KHOA")),200);
            check(call("POST",base+"/api/auth/login",null,Map.of("username","hv"+suffix,"password","Demo@12345")).statusCode()==401,"Locked account can still log in.");
            check(call("PUT",base+"/api/hoc-vu/tai-khoan/15",admin,Map.of("username","demo_admin","password","",
                    "fullName","Quản trị viên mẫu","email","demo_admin@example.edu.vn","role","QUAN_TRI","status","BI_KHOA")).statusCode()==400,
                    "Administrator could lock its own active session.");

            JsonNode profile=body(call("POST",base+"/api/hoc-vu/sinh-vien",pdt,Map.of("username","svhv"+suffix,
                    "password","Demo@12345","fullName","Sinh viên kiểm thử","email","svhv"+suffix+"@example.edu.vn",
                    "studentCode","SVHV"+suffix.substring(suffix.length()-8),"facultyId",1,"className","CTK-HV",
                    "major","Công nghệ thông tin","birthDate",LocalDate.of(2005,1,1).toString(),"studyStatus","DANG_HOC")),200);
            long studentId=profile.path("id").asLong();check(studentId>0,"Create student profile returned no ID.");
            String newStudentToken=login(base,"svhv"+suffix);
            check(body(call("GET",base+"/api/auth/me",newStudentToken,null),200).path("role").asText().equals("SINH_VIEN"),"New student account cannot authenticate.");
            check(body(call("GET",base+"/api/hoc-vu/sinh-vien?q="+profile.path("studentCode").asText(),pdt,null),200).size()==1,
                    "Student search by code failed.");
            body(call("PUT",base+"/api/hoc-vu/sinh-vien/"+studentId,pdt,Map.of("username","svhv"+suffix,"password","",
                    "fullName","Sinh viên đã sửa","email","svhv"+suffix+"@example.edu.vn","studentCode",profile.path("studentCode").asText(),
                    "facultyId",1,"className","CTK-HV","major","Khoa học máy tính","birthDate",LocalDate.of(2005,1,1).toString(),"studyStatus","BAO_LUU")),200);
            check(call("POST",base+"/api/hoc-vu/sinh-vien",student,Map.of()).statusCode()==403,"Student may not create a student profile.");
            System.out.println("PASS: HV-01 campus/internship unit CRUD, HV-02 account role/scope CRUD, HV-03 student profile CRUD/search, RBAC and status errors ("+assertions+" assertions).");
        }
    }
    private static String login(String base,String username)throws Exception{
        JsonNode node=body(call("POST",base+"/api/auth/login",null,Map.of("username",username,"password","Demo@12345")),200);
        return "Bearer "+node.path("token").asText();
    }
    private static HttpResponse<String> call(String method,String url,String token,Object body)throws Exception{
        HttpRequest.Builder b=HttpRequest.newBuilder(URI.create(url));if(token!=null)b.header("Authorization",token);
        if(body==null)b.method(method,HttpRequest.BodyPublishers.noBody());else b.header("Content-Type","application/json").method(method,HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        return HTTP.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }
    private static JsonNode body(HttpResponse<String> response,int status)throws Exception{
        check(response.statusCode()==status,"Expected HTTP "+status+" but received "+response.statusCode()+": "+response.body());return JSON.readTree(response.body());
    }
    private static int freePort()throws Exception{try(ServerSocket socket=new ServerSocket(0)){return socket.getLocalPort();}}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);assertions++;}
}
