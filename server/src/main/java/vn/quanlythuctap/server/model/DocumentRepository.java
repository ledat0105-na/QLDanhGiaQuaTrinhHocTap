package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.server.monitoring.DbMonitor;

/** Atomic aggregate per dossier. MySQL locks the parent, including first creation. */
public final class DocumentRepository {
    @FunctionalInterface public interface Change {
        List<Version> apply(List<Version> versions) throws BusinessException;
    }
    private final String url, user, password;
    private final ObjectMapper json;
    private WorkflowStore workflow;
    public DocumentRepository bind(WorkflowStore workflow){this.workflow=workflow;return this;}
    private final Map<Long, List<Version>> memory = new HashMap<>();
    private static final TypeReference<List<Version>> TYPE = new TypeReference<>() {};
    public DocumentRepository(ObjectMapper json, String url, String user, String password) {
        this.json = json; this.url = url; this.user = user; this.password = password;
    }
    public synchronized List<Version> read(long dossier) throws SQLException {
        if (url == null) return memory.getOrDefault(dossier, List.of());
        try (Connection c = DbMonitor.connect(url, user, password, "DocumentRepo")) { return read(c, dossier); }
    }
    public synchronized List<Version> change(long dossier, Change change) throws SQLException, BusinessException {
        if (url == null) {
            var old=memory.getOrDefault(dossier,List.of());
            List<Version> next = List.copyOf(change.apply(old));
            audit(null,dossier,old,next);
            memory.put(dossier, next); return next;
        }
        try (Connection c = DbMonitor.connect(url, user, password, "DocumentRepo")) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement p = c.prepareStatement("SELECT id_ho_so FROM ho_so_thuc_tap WHERE id_ho_so=? FOR UPDATE")) {
                    p.setLong(1, dossier);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                    }
                }
                var old=read(c,dossier);
                List<Version> next = List.copyOf(change.apply(old));
                try (PreparedStatement p = c.prepareStatement("INSERT INTO vb_document_state(id_ho_so,payload) VALUES (?,?) ON DUPLICATE KEY UPDATE payload=VALUES(payload)")) {
                    p.setLong(1, dossier); p.setString(2, encode(next)); p.executeUpdate();
                }
                project(c,dossier,next);
                audit(c,dossier,old,next);
                c.commit(); return next;
            } catch (SQLException | BusinessException | RuntimeException e) { c.rollback(); throw e; }
        }
    }
    private List<Version> read(Connection c, long dossier) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT payload FROM vb_document_state WHERE id_ho_so=?")) {
            p.setLong(1, dossier);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return List.of();
                try { return List.copyOf(json.readValue(r.getString(1), TYPE)); }
                catch (java.io.IOException e) { throw new SQLException("Dữ liệu văn bản không hợp lệ.", e); }
            }
        }
    }
    private String encode(List<Version> versions) throws SQLException {
        try { return json.writeValueAsString(versions); }
        catch (java.io.IOException e) { throw new SQLException("Không lưu được văn bản.", e); }
    }
    private void audit(Connection c,long dossier,List<Version> old,List<Version> next)throws SQLException,BusinessException {
        if(workflow==null)return;
        for(var version:next) {
            if(old.contains(version))continue;
            var event=version.history().get(version.history().size()-1);var actor=workflow.activeActor(event.accountId());
            var item=workflow.listWorkflowDossiers(actor.id()).stream().filter(d->d.id()==dossier).findFirst().orElseThrow(()->new BusinessException("Không đọc được phạm vi hồ sơ để bàn giao văn bản."));
            long faculty=workflow.listStudentProfiles("",null).stream().filter(s->s.accountId()==item.studentAccountId()).mapToLong(s->s.facultyId()).findFirst().orElseThrow();
            var state=workflow.pipeline().read(c,WorkflowPipeline.dossier(dossier));
            if(version.type().equals("DE_CUONG"))WorkflowIntegrity.editable(state);
            List<WorkflowPipeline.Recipient> people;var changes=new HashMap<String,String>();
            if(event.action().equals("TAO_PHIEN_BAN")||event.action().equals("RECEIVE"))people=List.of(new WorkflowPipeline.Recipient(actor.id(),actor.fullName(),actor.role(),actor.facultyId(),actor.internshipUnitId()));
            else if(!version.type().equals("DE_CUONG")) {
                String role;
                switch(event.action()) {
                    case "SUBMIT" -> {role="TRUONG_KHOA";changes.put("stage","CHO_KY_GIAY");}
                    case "SIGN" -> {role="HANH_CHINH";changes.put("stage","CHO_DONG_DAU");}
                    case "CHECK_ADMIN" -> {role="HANH_CHINH";}
                    case "RETURN" -> {role="GIAO_VU";changes.put("stage","VAN_BAN_TRA_LAI");}
                    case "STAMP" -> {role="HANH_CHINH";changes.put("stage","CHO_PHAT_HANH");}
                    case "ISSUE" -> {role="GIAO_VU";changes.put("stage","DA_PHAT_HANH");}
                    default -> {role="GIAO_VU";}
                }
                people=WorkflowFlow.recipients(workflow,role,role.equals("GIAO_VU")||role.equals("TRUONG_KHOA")?faculty:null,null);
            } else {
                var pending=new ArrayList<WorkflowPipeline.Recipient>();
                if(version.signatures().stream().noneMatch(s->s.role().equals("SINH_VIEN")))pending.addAll(WorkflowFlow.recipients(workflow,"SINH_VIEN",null,item.studentAccountId()));
                if(version.signatures().stream().noneMatch(s->s.role().equals("CTSV")))pending.addAll(WorkflowFlow.recipients(workflow,"NHAN_VIEN_CTSV",null,null));
                if(version.signatures().stream().noneMatch(s->s.role().equals("NGUOI_HUONG_DAN"))&&(!state.get("hostInstructor").isBlank()||item.advisorAccountId()!=null)) {
                    var advisor=workflow.activeActor(state.get("hostInstructor").isBlank()?item.advisorAccountId():Long.parseLong(state.get("hostInstructor")));pending.add(new WorkflowPipeline.Recipient(advisor.id(),advisor.fullName(),advisor.role(),advisor.facultyId(),advisor.internshipUnitId()));
                }
                people=pending.isEmpty()?WorkflowFlow.recipients(workflow,"GIAO_VU",faculty,null):List.copyOf(pending);
            }
            workflow.pipeline().save(c,WorkflowPipeline.dossier(dossier),state.transfer(actor,"VAN_BAN_"+event.action(),people,"Bàn giao "+version.code()+" / v"+version.revision(),version.contentHash(),changes));
        }
    }
    private void project(Connection c,long dossier,List<Version> versions) throws SQLException {
        for(Version v:versions) {
            long id;
            try(var p=c.prepareStatement("""
                INSERT INTO van_ban_va_phien_ban(id_dot,id_ho_so,ma_van_ban,so_phien_ban,loai_van_ban,duong_dan_tep,ma_bam_tep,trang_thai,id_nguoi_dong_dau,ngay_dong_dau,ngay_gui,ngay_nhan_lai,noi_nhan)
                SELECT x.id_dot,h.id_ho_so,?,?,?,?,?,?,?,?,?,?,? FROM ho_so_thuc_tap h JOIN xet_dieu_kien x ON x.id_xet=h.id_xet WHERE h.id_ho_so=?
                ON DUPLICATE KEY UPDATE trang_thai=VALUES(trang_thai),id_nguoi_dong_dau=VALUES(id_nguoi_dong_dau),ngay_dong_dau=VALUES(ngay_dong_dau),ngay_gui=VALUES(ngay_gui),ngay_nhan_lai=VALUES(ngay_nhan_lai)
                """)) {
                p.setString(1,v.code());p.setInt(2,v.revision());p.setString(3,v.type());
                p.setString(4,"/api/van-ban/ho-so/"+dossier+"/"+v.type()+"/"+v.revision()+"/export");
                p.setString(5,v.contentHash());p.setString(6,v.status());p.setObject(7,v.stampedBy());
                p.setObject(8,v.stampedAt()==null?null:Timestamp.valueOf(java.time.LocalDateTime.parse(v.stampedAt())));
                p.setObject(9,v.issuedAt()==null?null:Timestamp.valueOf(java.time.LocalDateTime.parse(v.issuedAt())));
                p.setObject(10,v.returnedAt()==null?null:java.sql.Date.valueOf(v.returnedAt()));p.setString(11,v.recipient());p.setLong(12,dossier);p.executeUpdate();
            }
            try(var p=c.prepareStatement("SELECT id_phien_ban FROM van_ban_va_phien_ban WHERE ma_van_ban=? AND so_phien_ban=?")) {
                p.setString(1,v.code());p.setInt(2,v.revision());try(var r=p.executeQuery()){if(!r.next())throw new SQLException("Không tìm thấy bản lưu văn bản.");id=r.getLong(1);}
            }
            for(var signature:v.signatures()) {
                try(var p=c.prepareStatement("INSERT INTO chu_ky_xac_nhan(id_phien_ban,id_nguoi_ky,vai_tro_ky,thoi_gian_ky,tham_chieu_chu_ky,trang_thai) SELECT ?,?,?,?,?,'HIEU_LUC' WHERE NOT EXISTS(SELECT 1 FROM chu_ky_xac_nhan WHERE id_phien_ban=? AND vai_tro_ky=?)")) {
                    p.setLong(1,id);p.setLong(2,signature.accountId());p.setString(3,signature.role());p.setTimestamp(4,Timestamp.valueOf(java.time.LocalDateTime.parse(signature.signedAt())));p.setString(5,signature.contentHash());p.setLong(6,id);p.setString(7,signature.role());p.executeUpdate();
                }
            }
            boolean latest=v.type().equals("DE_CUONG")&&versions.stream().noneMatch(n->n.type().equals(v.type())&&n.revision()>v.revision());
            if(latest) {
                try(var p=c.prepareStatement("INSERT INTO de_cuong_thuc_tap(id_ho_so,id_phien_ban,muc_tieu,noi_dung,ket_qua_du_kien,trang_thai) VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id_phien_ban=VALUES(id_phien_ban),muc_tieu=VALUES(muc_tieu),noi_dung=VALUES(noi_dung),ket_qua_du_kien=VALUES(ket_qua_du_kien),trang_thai=VALUES(trang_thai)")) {
                    p.setLong(1,dossier);p.setLong(2,id);p.setString(3,v.objectives());p.setString(4,v.content());p.setString(5,v.expectedResults());p.setString(6,v.status().equals("DA_KY")?"DA_XAC_NHAN":v.status());p.executeUpdate();
                }
            }
        }
    }
}
