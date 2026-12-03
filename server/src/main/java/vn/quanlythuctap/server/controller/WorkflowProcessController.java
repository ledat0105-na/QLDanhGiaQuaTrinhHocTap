package vn.quanlythuctap.server.controller;

import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.model.WorkflowPipeline.*;

@RestController
@RequestMapping("/api/quy-trinh")
public final class WorkflowProcessController {
    private final WorkflowProcessService process;private final InternshipController sessions;private final WorkflowExtensions extensions;
    public WorkflowProcessController(WorkflowProcessService process,InternshipController sessions,WorkflowExtensions extensions){this.process=process;this.sessions=sessions;this.extensions=extensions;}
    @GetMapping("/ho-so/{id}/nguoi-phu-trach")public Object contacts(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id)throws Exception{return process.contacts(actor(auth),id);}
    @GetMapping("/nhap")public Object draft(@RequestHeader(value="Authorization",required=false)String auth)throws Exception{return process.registrationDraft(actor(auth),null);}
    @PostMapping("/nhap")public Object draft(@RequestHeader(value="Authorization",required=false)String auth,@RequestBody Command command)throws Exception{return process.registrationDraft(actor(auth),command);}
    @GetMapping("/dot")public Object rounds(@RequestHeader(value="Authorization",required=false)String auth)throws Exception{return process.rounds(actor(auth));}
    @GetMapping("/so-bo")public List<WorkflowProcessService.Candidate> candidates(@RequestHeader(value="Authorization",required=false)String auth)throws Exception{return process.candidates(actor(auth));}
    @PostMapping("/so-bo/{student}")public State preliminary(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long student,@RequestBody Command command)throws Exception{return process.preliminary(actor(auth),student,command);}
    @GetMapping("/ho-so")public List<WorkflowProcessService.Case> cases(@RequestHeader(value="Authorization",required=false)String auth)throws Exception{return process.cases(actor(auth));}
    @PostMapping("/ho-so/{dossier}")public State process(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long dossier,@RequestBody Command command)throws Exception{return process.process(actor(auth),dossier,command);}
    @PostMapping("/ho-so/{dossier}/bao-cao")public State report(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long dossier,@RequestBody Command command)throws Exception{return process.finalReport(actor(auth),dossier,command);}
    @PostMapping("/ho-so/{dossier}/kiem-tra-cuoi-ky")public State finalChecklist(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long dossier,@RequestBody Command command)throws Exception{return process.finalChecklist(actor(auth),dossier,command);}
    @GetMapping("/dieu-hanh")public WorkflowProcessService.Report dashboard(@RequestHeader(value="Authorization",required=false)String auth,@RequestParam(required=false)Long facultyId,@RequestParam(required=false)Long roundId,@RequestParam(required=false)Long unitId,@RequestParam(required=false)String major)throws Exception{return process.report(actor(auth),facultyId,roundId,unitId,major);}
    @PostMapping("/ho-so/{dossier}/dieu-chinh")public State adjust(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long dossier,@RequestBody Command command)throws Exception{return extensions.dossier(actor(auth),dossier,command);}
    @PostMapping("/dot/{id}/ke-hoach")public State plan(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id,@RequestBody Command command)throws Exception{return extensions.round(actor(auth),id,command);}
    @GetMapping("/dot/{id}/ke-hoach")public State planState(@RequestHeader(value="Authorization",required=false)String auth,@PathVariable long id)throws Exception{long actor=actor(auth);if(process.rounds(actor).stream().noneMatch(r->r.id()==id))throw new BusinessException("Đợt ngoài phạm vi.");return process.storePipeline().read(WorkflowPipeline.round(id));}
    private long actor(String auth)throws Exception {try{return sessions.currentSession(AuthApiController.token(auth)).accountId();}catch(BusinessException e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,e.getMessage());}}
}
