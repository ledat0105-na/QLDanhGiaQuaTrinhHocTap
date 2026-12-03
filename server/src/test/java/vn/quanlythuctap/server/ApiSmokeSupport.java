package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

public final class ApiSmokeSupport implements AutoCloseable {
    public final ConfigurableApplicationContext context;
    private final String base;
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    private final HttpClient http=HttpClient.newHttpClient();
    public ApiSmokeSupport() throws Exception { this("demo"); }
    public ApiSmokeSupport(String mode) throws Exception {
        context=new SpringApplicationBuilder(ThucTapApplication.class).run("--server.port=0","--internship.mode="+mode,"--internship.registry-port="+freePort(),"--internship.service-port="+freePort());
        base="http://127.0.0.1:"+((ServletWebServerApplicationContext)context).getWebServer().getPort();
    }
    public String upload(String path,String token,String category)throws Exception {
        String boundary="EvidenceBoundary"+System.nanoTime();String content="--"+boundary+"\r\nContent-Disposition: form-data; name=\"category\"\r\n\r\n"+category+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\"minh-chung.txt\"\r\nContent-Type: text/plain\r\n\r\nMinh chung nghiep vu\r\n--"+boundary+"--\r\n";
        var request=HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+token).header("Content-Type","multipart/form-data; boundary="+boundary).POST(HttpRequest.BodyPublishers.ofString(content)).build();var response=http.send(request,HttpResponse.BodyHandlers.ofString());check(response.statusCode()==200,"Upload failed: "+response.body());return "asset:"+json.readTree(response.body()).path("id").asText();
    }
    public String login(String user)throws Exception {return post("/api/auth/login",null,Map.of("username",user,"password","Demo@12345")).path("token").asText();}
    public JsonNode get(String path,String token)throws Exception {return expect("GET",path,token,null,200);}
    public JsonNode post(String path,String token,Object body)throws Exception {return expect("POST",path,token,body,200);}
    public JsonNode put(String path,String token,Object body)throws Exception {return expect("PUT",path,token,body,200);}
    public JsonNode expect(String method,String path,String token,Object body,int expected)throws Exception {
        var request=HttpRequest.newBuilder(URI.create(base+path));if(token!=null)request.header("Authorization","Bearer "+token);
        if(body!=null)request.header("Content-Type","application/json");
        String text=body==null?"":body instanceof String s?s:json.writeValueAsString(body);
        request.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(text));
        var result=http.send(request.build(),HttpResponse.BodyHandlers.ofString());
        check(result.statusCode()==expected,method+" "+path+" expected "+expected+", got "+result.statusCode()+": "+result.body());
        if(result.body().isBlank()||!result.headers().firstValue("content-type").orElse("").contains("json"))return json.nullNode();
        return json.readTree(result.body());
    }
    public static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static int freePort()throws Exception {try(var socket=new ServerSocket(0)){return socket.getLocalPort();}}
    @Override public void close(){context.close();}
}
