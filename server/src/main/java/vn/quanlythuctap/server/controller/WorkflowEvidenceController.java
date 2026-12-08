package vn.quanlythuctap.server.controller;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import vn.quanlythuctap.server.model.WorkflowEvidence;

@RestController
@RequestMapping("/api/minh-chung")
public final class WorkflowEvidenceController {
    private final WorkflowEvidence evidence;private final InternshipController sessions;
    public WorkflowEvidenceController(WorkflowEvidence evidence,InternshipController sessions){this.evidence=evidence;this.sessions=sessions;}
    @GetMapping("/{resource}/{id}")public Object list(@RequestHeader("Authorization")String auth,@PathVariable String resource,@PathVariable long id)throws Exception{return evidence.list(actor(auth),resource,id);}
    @PostMapping("/{resource}/{id}")public Object upload(@RequestHeader("Authorization")String auth,@PathVariable String resource,@PathVariable long id,@RequestParam MultipartFile file,@RequestParam String category)throws Exception{return evidence.upload(actor(auth),resource,id,file.getOriginalFilename(),category,file.getBytes());}
    @GetMapping("/{resource}/{id}/{uuid}")public ResponseEntity<byte[]> download(@RequestHeader("Authorization")String auth,@PathVariable String resource,@PathVariable long id,@PathVariable String uuid)throws Exception{return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header("Content-Disposition","attachment; filename=minh-chung-"+uuid).header("X-Content-Type-Options","nosniff").body(evidence.download(actor(auth),resource,id,uuid));}
    private long actor(String auth)throws Exception{return sessions.currentSession(AuthApiController.token(auth)).accountId();}
}
