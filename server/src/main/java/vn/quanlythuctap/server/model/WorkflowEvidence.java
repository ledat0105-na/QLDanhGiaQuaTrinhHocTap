package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import vn.quanlythuctap.api.BusinessException;

/** Immutable files are separate from user-controlled filenames; metadata belongs to the locked aggregate. */
@Service
public final class WorkflowEvidence {
    public record Asset(String id,String filename,String sha256,long size,String category,int version,long uploadedBy,String at){}
    public static final long MAX_FILE_BYTES = 20L * 1024L * 1024L;
    private static final Set<String> DEFAULT_ALLOWED_EXTENSIONS = Set.of(
            "pdf", "png", "jpg", "jpeg", "doc", "docx", "xls", "xlsx", "txt", "zip", "csv");
    private static final ObjectMapper JSON=new ObjectMapper();
    private static final Path ROOT=Path.of(System.getenv().getOrDefault("WORKFLOW_UPLOAD_DIR","data/workflow-files")).toAbsolutePath().normalize();

    public static Set<String> allowedExtensions() {
        String env = System.getenv("WORKFLOW_ALLOWED_EXTENSIONS");
        if (env == null || env.isBlank()) return DEFAULT_ALLOWED_EXTENSIONS;
        Set<String> parsed = new HashSet<>();
        for (String part : env.split(",")) {
            String ext = part.trim().toLowerCase(Locale.ROOT);
            if (ext.startsWith(".")) ext = ext.substring(1);
            if (!ext.isBlank()) parsed.add(ext);
        }
        return parsed.isEmpty() ? DEFAULT_ALLOWED_EXTENSIONS : Set.copyOf(parsed);
    }

    public static String sanitizeAndValidateFilename(String filename) throws BusinessException {
        if (filename == null || filename.isBlank()) {
            throw new BusinessException("Tên tệp không hợp lệ.");
        }
        if (filename.contains("..") || filename.contains("/") || filename.contains("\\") || filename.indexOf('\0') >= 0) {
            throw new BusinessException("Tên tệp không hợp lệ hoặc chứa ký tự điều hướng đường dẫn.");
        }
        String clean = filename.replaceAll("[\\p{Cntrl}]", "").trim();
        if (clean.isBlank() || clean.length() > 200) {
            throw new BusinessException("Tên tệp không hợp lệ.");
        }
        int dot = clean.lastIndexOf('.');
        String ext = (dot > 0 && dot < clean.length() - 1) ? clean.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (ext.isEmpty() || !allowedExtensions().contains(ext)) {
            throw new BusinessException("Định dạng tệp không được phép (chỉ chấp nhận: " + String.join(", ", allowedExtensions()) + ").");
        }
        return clean;
    }
    private final WorkflowStore store;
    private final WorkflowProcessService process;
    public WorkflowEvidence(WorkflowStore store,WorkflowProcessService process){this.store=store;this.process=process;}
    public String key(long actor,String resource,long id)throws Exception{
        if(resource.equals("ho-so")){
            if(process.cases(actor).stream().noneMatch(c->c.dossier().id()==id))throw new BusinessException("Hồ sơ ngoài phạm vi.");
            return WorkflowPipeline.dossier(id);
        }
        if(resource.equals("dot")){
            if(process.rounds(actor).stream().noneMatch(r->r.id()==id))throw new BusinessException("Đợt thực tập ngoài phạm vi.");
            return WorkflowPipeline.round(id);
        }
        if(!resource.equals("sinh-vien"))throw new BusinessException("Nguồn minh chứng không hợp lệ.");
        var account=store.activeActor(actor);
        var student=store.listStudents(0).stream().filter(s->s.studentId()==id).findFirst().orElseThrow(()->new BusinessException("Không tìm thấy sinh viên."));
        if(account.role().equals("SINH_VIEN")){if(student.accountId()!=actor)throw new BusinessException("Không phải hồ sơ của bạn.");}
        else {WorkflowFlow.role(account,"GIAO_VU","PHO_KHOA","TRUONG_KHOA","NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","BAN_GIAM_HIEU");store.requireFacultyScope(actor,student.departmentId());}
        return WorkflowPipeline.student(id);
    }
    public Asset upload(long actor,String resource,long id,String filename,String category,byte[] bytes)throws Exception{
        String key=key(actor,resource,id);var account=store.activeActor(actor);
        if(Set.of("BAN_GIAM_HIEU","HANH_CHINH","PHO_KHOA","TRUONG_KHOA").contains(account.role()))throw new BusinessException("Vai trò xem/duyệt không được thay minh chứng của người lập.");
        if(bytes.length==0||bytes.length>MAX_FILE_BYTES)throw new BusinessException("Tệp cần từ 1 byte đến 20 MB.");
        if(category==null||!Set.of("HOC_VU","CTSV","BAO_CAO","XAC_NHAN_DON_VI","BIEN_BAN","PHU_LUC","SAN_PHAM").contains(category))throw new BusinessException("Chọn loại minh chứng hợp lệ.");
        String name=sanitizeAndValidateFilename(filename);
        Files.createDirectories(ROOT);String uuid=UUID.randomUUID().toString(),hash=hash(bytes);Path target=ROOT.resolve(uuid).normalize();if(!target.startsWith(ROOT))throw new BusinessException("Đường dẫn lưu tệp không hợp lệ.");Files.write(target,bytes,StandardOpenOption.CREATE_NEW);
        String finalName=name;
        try {
            var state=store.pipeline().change(key,(c,old)->{
                if(resource.equals("ho-so"))WorkflowIntegrity.editable(old);
                int version=(int)old.values().keySet().stream().filter(k->k.startsWith("asset:")).count()+1;
                Asset asset=new Asset(uuid,finalName,hash,bytes.length,category,version,actor,LocalDateTime.now().toString());
                try{return old.transfer(account,"TAI_MINH_CHUNG",List.of(new WorkflowPipeline.Recipient(actor,account.fullName(),account.role(),account.facultyId(),account.internshipUnitId())),"Tệp "+finalName+" / v"+version,"asset:"+uuid,Map.of("asset:"+uuid,JSON.writeValueAsString(asset)));}
                catch(java.io.IOException e){throw new java.sql.SQLException("Không lưu được thông tin tệp.",e);}
            });
            return JSON.readValue(state.get("asset:"+uuid),Asset.class);
        }catch(Exception e){Files.deleteIfExists(target);throw e;}
    }
    public List<Asset> list(long actor,String resource,long id)throws Exception{
        var state=store.pipeline().read(key(actor,resource,id));var result=new ArrayList<Asset>();
        for(var entry:state.values().entrySet())if(entry.getKey().startsWith("asset:"))result.add(JSON.readValue(entry.getValue(),Asset.class));
        result.sort(Comparator.comparingInt(Asset::version));return List.copyOf(result);
    }
    public byte[] download(long actor,String resource,long id,String uuid)throws Exception{
        if(uuid==null||!uuid.matches("[0-9a-fA-F-]{36}"))throw new BusinessException("Mã tệp minh chứng không hợp lệ.");
        String key=key(actor,resource,id);var state=store.pipeline().read(key);require(store,null,key,"asset:"+uuid);
        Path target=ROOT.resolve(uuid).normalize();if(!target.startsWith(ROOT))throw new BusinessException("Đường dẫn tệp không hợp lệ.");
        return Files.readAllBytes(target);
    }
    public static void require(WorkflowStore store,java.sql.Connection c,String key,String reference)throws java.sql.SQLException,BusinessException {
        if(reference==null||!reference.matches("asset:[0-9a-fA-F-]{36}"))throw new BusinessException("Cần tải tệp minh chứng và chọn phiên bản đã lưu.");
        var state=store.pipeline().read(c,key);String encoded=state.get(reference);
        if(encoded.isBlank())throw new BusinessException("Minh chứng không thuộc hồ sơ này.");
        try {var asset=JSON.readValue(encoded,Asset.class);byte[] data=Files.readAllBytes(ROOT.resolve(asset.id()));if(!hash(data).equals(asset.sha256()))throw new BusinessException("Tệp minh chứng bị thay đổi hoặc hỏng.");}
        catch(BusinessException e){throw e;}catch(Exception e){throw new BusinessException("Không đọc được tệp minh chứng đã lưu.");}
    }
    private static String hash(byte[] bytes)throws java.security.NoSuchAlgorithmException{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
}
