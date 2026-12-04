package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.DocumentTypes.Template;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.api.InternshipTypes.Dossier;
import vn.quanlythuctap.api.InternshipTypes.Session;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.socket.*;

@SocketEndpoint("/api/van-ban")
public final class DocumentApiController {
    public record ActionRequest(String type, int revision, String action, String detail) {}

    private final DocumentService documents;
    private final InternshipController sessions;

    public DocumentApiController(DocumentService documents, InternshipController sessions) {
        this.documents = documents;
        this.sessions = sessions;
    }

    @SocketRoute(operation = "READ", value = "/templates")
    public List<Template> templates(@SocketToken String token) throws SQLException {
        current(token);
        return documents.templates();
    }

    @SocketRoute(operation = "READ", value = "/ho-so")
    public Dossier[] dossiers(@SocketToken String token) throws SQLException {
        return documents.dossiers(current(token));
    }

    @SocketRoute(operation = "READ", value = "/ho-so/{dossierId}")
    public List<Version> versions(@SocketToken String token, @SocketPath("dossierId") long dossierId)
            throws SQLException {
        try {
            return documents.versions(current(token), dossierId);
        } catch (BusinessException e) {
            throw SocketFailure.forbidden(e.getMessage());
        }
    }

    @SocketRoute(operation = "READ", value = "/ho-so/{dossierId}/{type}/{revision}/export")
    public SocketFileDownload export(@SocketToken String token,
                                     @SocketPath("dossierId") long dossierId,
                                     @SocketPath("type") String type,
                                     @SocketPath("revision") int revision) throws Exception {
        Version version = versions(token, dossierId).stream()
                .filter(v -> v.type().equals(type) && v.revision() == revision)
                .findFirst()
                .orElseThrow(() -> SocketFailure.notFound("Không tìm thấy phiên bản văn bản."));
        byte[] bytes = SocketProtocol.JSON.writeValueAsBytes(version);
        return new SocketFileDownload("document-" + dossierId + "-" + revision + ".json", "application/json", bytes);
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossierId}")
    public Version create(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                          @SocketBody Draft draft) throws SQLException {
        try {
            if (draft == null) throw SocketFailure.badRequest("Thiếu nội dung văn bản.");
            return documents.create(current(token), dossierId, draft);
        } catch (BusinessException e) {
            throw SocketFailure.badRequest(e.getMessage());
        }
    }

    @SocketRoute(operation = "CREATE", value = "/ho-so/{dossierId}/thao-tac")
    public Version act(@SocketToken String token, @SocketPath("dossierId") long dossierId,
                       @SocketBody ActionRequest request) throws SQLException {
        try {
            if (request == null || request.type() == null || request.action() == null || request.revision() < 1)
                throw SocketFailure.badRequest("Thiếu loại, phiên bản hoặc thao tác văn bản.");
            return documents.act(current(token), dossierId, request.type(), request.revision(),
                    request.action(), request.detail());
        } catch (BusinessException e) {
            throw SocketFailure.badRequest(e.getMessage());
        }
    }

    private Session current(String token) throws SQLException {
        try {
            return sessions.currentSession(AuthApiController.requireToken(token));
        } catch (BusinessException e) {
            throw SocketFailure.unauthorized(e.getMessage());
        }
    }
}
