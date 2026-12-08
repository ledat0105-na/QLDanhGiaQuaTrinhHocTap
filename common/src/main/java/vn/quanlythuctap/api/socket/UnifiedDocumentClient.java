package vn.quanlythuctap.api.socket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.DocumentTypes.Template;
import vn.quanlythuctap.api.DocumentTypes.Version;
import vn.quanlythuctap.api.InternshipRemote.Dossier;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Typed client for VB-01..03 documents & 3-party signing over Unified TLS Socket Gateway (port 9443).
 * Replaces legacy raw-socket {@link vn.quanlythuctap.api.DocumentSocketClient} (port 9090).
 */
public final class UnifiedDocumentClient implements AutoCloseable {
    private final UnifiedSocketClient client;
    private final ObjectMapper json = ProtocolEnvelope.mapper();

    public UnifiedDocumentClient(String host, int port) {
        this(new UnifiedSocketClient(host, port));
    }

    public UnifiedDocumentClient(UnifiedSocketClient client) {
        this.client = client;
    }

    public Session login(String username, char[] password) throws IOException, BusinessException {
        try {
            Response r = sendOrThrow("LOGIN", "", Map.of("username", username, "password", new String(password)));
            return json.treeToValue(r.payload(), Session.class);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    public void logout(String token) throws IOException, BusinessException {
        sendOrThrow("LOGOUT", token, null);
    }

    public Dossier[] dossiers(String token) throws IOException, BusinessException {
        Response r = sendOrThrow("DOC_DOSSIERS", token, Map.of());
        return json.treeToValue(r.payload(), Dossier[].class);
    }

    public List<Template> templates(String token) throws IOException, BusinessException {
        Response r = sendOrThrow("DOC_TEMPLATES", token, Map.of());
        return json.convertValue(r.payload(), new TypeReference<List<Template>>() {});
    }

    public List<Version> versions(String token, long dossierId) throws IOException, BusinessException {
        Response r = sendOrThrow("DOC_VERSIONS", token, Map.of("dossierId", dossierId));
        return json.convertValue(r.payload(), new TypeReference<List<Version>>() {});
    }

    public Version create(String token, long dossierId, Draft draft) throws IOException, BusinessException {
        Response r = sendOrThrow("DOC_CREATE", token, Map.of("dossierId", dossierId, "draft", draft));
        return json.treeToValue(r.payload(), Version.class);
    }

    public Version act(String token, long dossierId, String type, int revision, String action, String detail)
            throws IOException, BusinessException {
        String unifiedAction = action != null && action.startsWith("DOC_") ? action : "DOC_" + action;
        Response r = sendOrThrow(unifiedAction, token, Map.of(
                "dossierId", dossierId,
                "type", type == null ? "" : type,
                "revision", revision,
                "detail", detail == null ? "" : detail
        ));
        return json.treeToValue(r.payload(), Version.class);
    }

    private Response sendOrThrow(String action, String token, Object payload) throws IOException, BusinessException {
        Response r = client.send(action, token == null ? "" : token, payload);
        if (!r.success()) {
            throw new BusinessException(r.message() == null || r.message().isBlank() ? "Lỗi xử lý văn bản." : r.message());
        }
        return r;
    }

    @Override
    public void close() {
        client.close();
    }
}
