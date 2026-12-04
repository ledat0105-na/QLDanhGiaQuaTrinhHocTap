package vn.quanlythuctap.server.controller;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api/minh-chung")
public final class WorkflowEvidenceController {
    private final WorkflowEvidence evidence;
    private final InternshipController sessions;

    public WorkflowEvidenceController(WorkflowEvidence evidence, InternshipController sessions) {
        this.evidence = evidence;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/{resource}/{id}")
    public Object list(@SocketToken String token,
                       @SocketPath("resource") String resource,
                       @SocketPath("id") long id) throws Exception {
        return evidence.list(actor(token), resource, id);
    }

    @SocketRoute(operation = "CREATE", value = "/{resource}/{id}")
    public Object upload(@SocketToken String token,
                         @SocketPath("resource") String resource,
                         @SocketPath("id") long id,
                         SocketFileUpload file,
                         @SocketParam("category") String category) throws Exception {
        if (file == null) throw SocketFailure.badRequest("Thiếu tệp minh chứng cần tải lên.");
        return evidence.upload(actor(token), resource, id, file.fileName(), category, file.bytes());
    }

    @SocketRoute(operation = "READ", value = "/{resource}/{id}/{uuid}")
    public SocketFileDownload download(@SocketToken String token,
                                       @SocketPath("resource") String resource,
                                       @SocketPath("id") long id,
                                       @SocketPath("uuid") String uuid) throws Exception {
        byte[] bytes = evidence.download(actor(token), resource, id, uuid);
        return new SocketFileDownload("minh-chung-" + uuid, "application/octet-stream", bytes);
    }

    private long actor(String token) throws Exception {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token)).accountId();
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }
}
