package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.monitoring.DbMonitor;

/** Persisted hand-offs; writes lock the student/dossier and share existing JDBC transactions. */
public final class WorkflowPipeline {
    public record Recipient(long accountId,String name,String role,Long facultyId,Long unitId) {}
    public record Transfer(long sequence,long senderId,String senderName,String action,String fromStage,String toStage,
                           List<Recipient> recipients,String at,String note,String evidence) {}
    public record State(Map<String,String> values,List<Transfer> transfers) {
        public State {values=values==null?Map.of():Map.copyOf(values);transfers=transfers==null?List.of():List.copyOf(transfers);}
        public static State empty(){return new State(Map.of(),List.of());}
        public String get(String key){return values.getOrDefault(key,"");}
        public boolean yes(String key){return "true".equals(get(key));}
        public State transfer(WorkflowStore.ManagedAccount actor,String action,List<Recipient> recipients,String note,String evidence,Map<String,String> changes) {
            var next=new HashMap<>(values);next.remove("taskDeadline");next.putAll(changes);next.put("updatedAt",LocalDateTime.now().toString());
            var history=new ArrayList<>(transfers);
            history.add(new Transfer(history.size()+1L,actor.id(),actor.fullName(),action,get("stage"),next.getOrDefault("stage",""),List.copyOf(recipients),LocalDateTime.now().toString(),note,evidence));
            return new State(next,history);
        }
    }
    public record Command(String action,String note,String evidence,String result,String deadline,List<String> checklist,Map<String,String> data) {
        public Command { data=data==null?Map.of():Map.copyOf(data); }
        public Command(String action,String note,String evidence,String result,String deadline,List<String> checklist){this(action,note,evidence,result,deadline,checklist,Map.of());}
    }
    @FunctionalInterface public interface Work {State apply(Connection c,State old)throws SQLException,BusinessException;}
    @FunctionalInterface public interface TransferListener {void onTransfer(Connection c,String key,Transfer transfer)throws SQLException;}
    private final ObjectMapper json=new ObjectMapper();
    private final String url,user,password;
    private final Map<String,State> memory=new HashMap<>();
    private volatile TransferListener listener;
    public WorkflowPipeline(String url,String user,String password){this.url=url;this.user=user;this.password=password;}
    public void setTransferListener(TransferListener listener){this.listener=listener;}
    public static String dossier(long id){return "dossier:"+id;}
    public static String round(long id){return "round:"+id;}
    public static String student(long id){return "student:"+id;}
    public synchronized State memory(String key){return memory.getOrDefault(key,State.empty());}
    public synchronized void memory(String key,State state){memory.put(key,state);}
    public State read(String key)throws SQLException {
        if(url==null)return memory(key);
        try(var c=DbMonitor.connect(url,user,password,"WorkflowPipeline")){return read(c,key);}
    }
    public State read(Connection c,String key)throws SQLException {
        if(c==null)return memory(key);
        try(var p=c.prepareStatement("SELECT payload FROM luong_ban_giao WHERE resource_key=?")) {
            p.setString(1,key);try(var r=p.executeQuery()){if(!r.next())return State.empty();try{return json.readValue(r.getString(1),State.class);}catch(Exception e){throw new SQLException("Không đọc được luồng bàn giao.",e);}}
        }
    }
    public void save(Connection c,String key,State state)throws SQLException {
        if(c==null){memory(key,state);return;}
        try(var p=c.prepareStatement("INSERT INTO luong_ban_giao(resource_key,payload) VALUES(?,?) ON DUPLICATE KEY UPDATE payload=VALUES(payload)")) {
            p.setString(1,key);try{p.setString(2,json.writeValueAsString(state));}catch(Exception e){throw new SQLException("Không lưu được luồng bàn giao.",e);}p.executeUpdate();
        }
    }
    public synchronized State change(String key,Work work)throws SQLException,BusinessException {
        if(url==null){
            var old=memory(key);
            var next=work.apply(null,old);
            memory(key,next);
            notifyIfTransferred(null,key,old,next);
            return next;
        }
        try(var c=DbMonitor.connect(url,user,password,"WorkflowPipeline")) {
            c.setAutoCommit(false);
            try {
                boolean student=key.startsWith("student:");long id=Long.parseLong(key.substring(key.indexOf(':')+1));
                try(var p=c.prepareStatement(student?"SELECT id_sinh_vien FROM sinh_vien WHERE id_sinh_vien=? FOR UPDATE":key.startsWith("round:")?"SELECT id_dot FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=? FOR UPDATE":"SELECT id_ho_so FROM ho_so_thuc_tap WHERE id_ho_so=? FOR UPDATE")) {
                    p.setLong(1,id);try(var r=p.executeQuery()){if(!r.next())throw new BusinessException("Không tìm thấy hồ sơ cần bàn giao.");}
                }
                var old=read(c,key);var next=work.apply(c,old);save(c,key,next);
                notifyIfTransferred(c,key,old,next);
                c.commit();return next;
            }catch(SQLException|BusinessException|RuntimeException e){c.rollback();throw e;}
        }
    }
    private void notifyIfTransferred(Connection c,String key,State old,State next)throws SQLException {
        var l=listener;
        if(l==null||next.transfers().size()<=old.transfers().size())return;
        l.onTransfer(c,key,next.transfers().get(next.transfers().size()-1));
    }
    public static void stage(State state,String expected)throws BusinessException {
        if(!state.get("stage").equals(expected))throw new BusinessException("Hồ sơ phải ở bước "+expected+" trước khi thực hiện thao tác này.");
    }
}
