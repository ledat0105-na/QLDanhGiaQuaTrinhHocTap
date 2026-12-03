package vn.quanlythuctap.client;

import com.sun.net.httpserver.HttpServer;
import java.awt.Window;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import vn.quanlythuctap.api.InternshipRemote.Session;

/** Exercises the role-specific Swing workflow screen against a local in-memory HTTP fixture. */
public final class WorkflowWindowSmoke {
    private record Role(String name,String stage,int dossierActions,int preliminaryActions,int planActions){}
    private static final List<Role> ROLES=List.of(
            new Role("NHAN_VIEN_DAO_TAO","CHO_XAC_MINH",1,3,0),
            new Role("PHO_PHONG_DAO_TAO","CHO_XAC_MINH",1,3,0),
            new Role("NHAN_VIEN_CTSV","CHO_XAC_MINH",1,2,0),
            new Role("PHO_PHONG_CTSV","CHO_XAC_MINH",1,2,0),
            new Role("GIAO_VU","GIAO_VU_VONG_1",2,0,5),
            new Role("PHO_KHOA","CHO_PHO_KHOA",1,0,1),
            new Role("TRUONG_KHOA","CHO_TRUONG_KHOA",2,0,1),
            new Role("BAN_GIAM_HIEU","DANG_THUC_TAP",1,0,2),
            new Role("HANH_CHINH","DANG_THUC_TAP",0,0,0),
            new Role("SINH_VIEN","DANG_THUC_TAP",2,0,0),
            new Role("DON_VI_THUC_TAP","CHO_DON_VI_XAC_NHAN",2,0,0),
            new Role("NGUOI_QUAN_LY_THUC_TAP","DANG_THUC_TAP",2,0,0),
            new Role("NGUOI_HUONG_DAN","DANG_THUC_TAP",1,0,0),
            new Role("GIANG_VIEN_HUONG_DAN","DANG_THUC_TAP",1,0,0),
            new Role("QUAN_TRI","DANG_THUC_TAP",0,0,0));

    public static void main(String[] args)throws Exception{
        var counts=new java.util.concurrent.ConcurrentHashMap<String,AtomicInteger>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        try{
            server.createContext("/api/quy-trinh/ho-so",e->{String role=e.getRequestHeaders().getFirst("Authorization").replace("Bearer ","");String json="[{\"dossier\":{\"id\":1,\"studentCode\":\"SV001\",\"studentName\":\"Sinh viên kiểm thử\",\"status\":\"CHO_DUYET\"},\"process\":{\"values\":{\"stage\":\""+stage(role)+"\"},\"transfers\":[]}}]";respond(e,json);counts.computeIfAbsent(role+"/ho-so",k->new AtomicInteger()).incrementAndGet();});
            server.createContext("/api/quy-trinh/so-bo",e->{String role=e.getRequestHeaders().getFirst("Authorization").replace("Bearer ","");respond(e,"[{\"student\":{\"studentId\":1,\"studentCode\":\"SV001\",\"fullName\":\"Sinh viên kiểm thử\"},\"process\":{\"values\":{\"stage\":\""+stage(role)+"\"},\"transfers\":[]}}]");counts.computeIfAbsent(role+"/so-bo",k->new AtomicInteger()).incrementAndGet();});
            server.createContext("/api/quy-trinh/dot",e->{String role=e.getRequestHeaders().getFirst("Authorization").replace("Bearer ","");respond(e,"[{\"id\":1,\"name\":\"Đợt kiểm thử\",\"status\":\"NHAP\",\"process\":{\"values\":{\"stage\":\""+stage(role)+"\"},\"transfers\":[]}}]");counts.computeIfAbsent(role+"/dot",k->new AtomicInteger()).incrementAndGet();});
            server.start();String base="http://127.0.0.1:"+server.getAddress().getPort();
            for(var role:ROLES){
                var actor=new Session(role.name(),1,role.name(),role.name(),role.name().equals("SINH_VIEN"),role.name().equals("TRUONG_KHOA"));
                JFrame window=edt(()->{var w=new WorkflowWindow(actor,base);w.setVisible(true);return w;});
                await(()->edt(()->rows(window)==1),"Tải hồ sơ "+role.name());check(edt(()->actions(window)==role.dossierActions()),"Sai thao tác hồ sơ cho "+role.name());
                switchMode(window,1,role,"so-bo",role.preliminaryActions(),counts);
                switchMode(window,2,role,"dot",role.planActions(),counts);
                edt(()->{window.dispose();return null;});
            }
            edt(()->{for(Window w:Window.getWindows())w.dispose();return null;});
            System.out.println("Workflow Swing UI smoke OK: "+ROLES.size()+" roles, three work queues per role.");
        } finally { server.stop(0); }
    }
    private static void switchMode(JFrame window,int mode,Role role,String endpoint,int expected,Map<String,AtomicInteger> counts)throws Exception{
        String key=role.name()+"/"+endpoint;int before=counts.computeIfAbsent(key,k->new AtomicInteger()).get();
        edt(()->{field(window,"mode",JComboBox.class).setSelectedIndex(mode);return null;});
        await(()->counts.get(key).get()>before&&edt(()->rows(window)==1&&actions(window)==expected),"Tải "+endpoint+" cho "+role.name());
    }
    private static String stage(String role){return ROLES.stream().filter(r->r.name().equals(role)).findFirst().orElseThrow().stage();}
    private static void respond(com.sun.net.httpserver.HttpExchange exchange,String body)throws java.io.IOException{byte[] bytes=body.getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}}
    private static int rows(JFrame w)throws Exception{return ((List<?>)field(w,"rows",List.class)).size();}
    private static int actions(JFrame w)throws Exception{return ((JComboBox<?>)field(w,"actions",JComboBox.class)).getItemCount();}
    private static <T>T field(Object target,String name,Class<T> type)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return type.cast(f.get(target));}
    private static <T>T edt(Callable<T> action)throws Exception{var task=new FutureTask<>(action);SwingUtilities.invokeAndWait(task);return task.get();}
    private static void await(Callable<Boolean> condition,String label)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);while(System.nanoTime()<end){if(condition.call())return;Thread.sleep(50);}throw new AssertionError("Timeout: "+label);}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
