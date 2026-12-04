package vn.quanlythuctap.server.controller;

import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.model.WorkflowPipeline.*;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api/quy-trinh")
public final class WorkflowProcessController {
    private final WorkflowProcessService process;
    private final InternshipController sessions;
    private final WorkflowExtensions extensions;

    public WorkflowProcessController(WorkflowProcessService process, InternshipController sessions,
                                     WorkflowExtensions extensions) {
        this.process = process;
        this.sessions = sessions;
        this.extensions = extensions;
    }

    @SocketRoute(operation = "READ", value = "/ho-so/{id}/nguoi-phu-trach")
    public Object contacts(@SocketToken String token, @SocketPath("id") long id) throws Exception {
        return process.contacts(actor(token), id);
    }

    @SocketRoute(operation = "READ", value = "/nhap")
    public Object draft(@SocketToken String token) throws Exception {
        return process.registrationDraft(actor(token), null);
    }

    @SocketRoute(operation = "CREATE", value = "/nhap")
    public Object draft(@SocketToken String token, @SocketBody Command command) throws Exception {
        return process.registrationDraft(actor(token), command);
    }

    @SocketRoute(operation = "READ", value = "/dot")
    public Object rounds(@SocketToken String token) throws Exception {
        return process.rounds(actor(token));
    }

    @SocketRoute(operation = "READ", value = "/so-bo")
    public List<WorkflowProcessService.Candidate> candidates(@SocketToken String token) throws Exception {
        return process.candidates(actor(token));
    }

    @SocketRoute(operation = "CREATE", value = "/so-bo/{student}")
    public State preliminary(@SocketToken String token, @SocketPath("student") long student,
                             @SocketBody Command command) throws Exception {
        return process.preliminary(actor(token), student, command);
    }

    @SocketRoute(operation = "READ", value = "/ho-so")
    public List<WorkflowProcessService.Case> cases(@SocketToken String token) throws Exception {
        return process.cases(actor(token));
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossier}")
    public State process(@SocketToken String token, @SocketPath("dossier") long dossier,
                         @SocketBody Command command) throws Exception {
        return process.process(actor(token), dossier, command);
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossier}/bao-cao")
    public State report(@SocketToken String token, @SocketPath("dossier") long dossier,
                        @SocketBody Command command) throws Exception {
        return process.finalReport(actor(token), dossier, command);
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossier}/kiem-tra-cuoi-ky")
    public State finalChecklist(@SocketToken String token, @SocketPath("dossier") long dossier,
                                @SocketBody Command command) throws Exception {
        return process.finalChecklist(actor(token), dossier, command);
    }

    @SocketRoute(operation = "READ", value = "/dieu-hanh")
    public WorkflowProcessService.Report dashboard(@SocketToken String token,
                                                   @SocketParam(value = "facultyId", required = false) Long facultyId,
                                                   @SocketParam(value = "roundId", required = false) Long roundId,
                                                   @SocketParam(value = "unitId", required = false) Long unitId,
                                                   @SocketParam(value = "major", required = false) String major) throws Exception {
        return process.report(actor(token), facultyId, roundId, unitId, major);
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossier}/dieu-chinh")
    public State adjust(@SocketToken String token, @SocketPath("dossier") long dossier,
                        @SocketBody Command command) throws Exception {
        return extensions.dossier(actor(token), dossier, command);
    }

    @SocketRoute(operation = "CREATE", value = "/dot/{id}/ke-hoach")
    public State plan(@SocketToken String token, @SocketPath("id") long id,
                      @SocketBody Command command) throws Exception {
        return extensions.round(actor(token), id, command);
    }

    @SocketRoute(operation = "READ", value = "/dot/{id}/ke-hoach")
    public State planState(@SocketToken String token, @SocketPath("id") long id) throws Exception {
        long actor = actor(token);
        if (process.rounds(actor).stream().noneMatch(r -> r.id() == id))
            throw new BusinessException("Đợt ngoài phạm vi.");
        return process.storePipeline().read(WorkflowPipeline.round(id));
    }

    private long actor(String token) throws Exception {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token)).accountId();
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }
}
