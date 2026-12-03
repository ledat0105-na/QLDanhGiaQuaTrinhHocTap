package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.DocumentTypes.Template;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.controller.WorkflowApiController.ApiMessage;

@RestController
@RequestMapping("/api/van-ban")
public final class DocumentApiController {
    public record ActionRequest(String type, int revision, String action, String detail) {}

    private final DocumentService documents;
    private final InternshipController sessions;

    public DocumentApiController(DocumentService documents, InternshipController sessions) {
        this.documents = documents;
        this.sessions = sessions;
    }

    @GetMapping("/templates")
    public List<Template> templates(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException {
        current(authorization);
        return documents.templates();
    }

    @GetMapping("/ho-so")
    public vn.quanlythuctap.api.InternshipRemote.Dossier[] dossiers(
            @RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        return documents.dossiers(current(authorization));
    }

    @GetMapping("/ho-so/{dossierId}")
    public List<Version> versions(@RequestHeader(value = "Authorization", required = false) String authorization,
                                  @PathVariable long dossierId)
            throws RemoteException, SQLException {
        try {
            return documents.versions(current(authorization), dossierId);
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage());
        }
    }

    @GetMapping("/ho-so/{dossierId}/{type}/{revision}/export")
    public org.springframework.http.ResponseEntity<Version> export(
            @RequestHeader(value="Authorization",required=false) String authorization,
            @PathVariable long dossierId,@PathVariable String type,@PathVariable int revision)
            throws RemoteException,SQLException {
        var version=versions(authorization,dossierId).stream().filter(v->v.type().equals(type)&&v.revision()==revision)
                .findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Không tìm thấy phiên bản văn bản."));
        return org.springframework.http.ResponseEntity.ok().header("Content-Disposition","attachment; filename=document-"+dossierId+"-"+revision+".json").body(version);
    }

    @PostMapping("/ho-so/{dossierId}")
    public Version create(@RequestHeader(value = "Authorization", required = false) String authorization,
                          @PathVariable long dossierId, @RequestBody Draft draft)
            throws RemoteException, SQLException {
        try {
            if (draft == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu nội dung văn bản.");
            return documents.create(current(authorization), dossierId, draft);
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @PostMapping("/ho-so/{dossierId}/thao-tac")
    public Version act(@RequestHeader(value = "Authorization", required = false) String authorization,
                       @PathVariable long dossierId, @RequestBody ActionRequest request)
            throws RemoteException, SQLException {
        try {
            if (request == null || request.type() == null || request.action() == null || request.revision() < 1)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu loại, phiên bản hoặc thao tác văn bản.");
            return documents.act(current(authorization), dossierId, request.type(), request.revision(),
                    request.action(), request.detail());
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private Session current(String authorization) throws RemoteException {
        try {
            return sessions.currentSession(AuthApiController.token(authorization));
        } catch (BusinessException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        }
    }
}
