package vn.quanlythuctap.api.socket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.GradeTypes.Component;
import vn.quanlythuctap.api.GradeTypes.DraftRow;
import vn.quanlythuctap.api.GradeTypes.Group;
import vn.quanlythuctap.api.GradeTypes.View;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Typed client for HAI-01..03 grade entry over the Unified TLS Socket Gateway (port 9443).
 * Replaces legacy raw-socket {@link vn.quanlythuctap.api.GradeSocketClient} (port 9091).
 */
public final class UnifiedGradeClient implements AutoCloseable {
    private final UnifiedSocketClient client;
    private final ObjectMapper json = ProtocolEnvelope.mapper();

    public UnifiedGradeClient(String host, int port) {
        this(new UnifiedSocketClient(host, port));
    }

    public UnifiedGradeClient(UnifiedSocketClient client) {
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

    public List<Group> groups(String token) throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_GROUPS", token, Map.of());
        return json.convertValue(r.payload(), new TypeReference<List<Group>>() {});
    }

    public View view(String token, long round) throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_VIEW", token, Map.of("roundId", round));
        return json.treeToValue(r.payload(), View.class);
    }

    public View configure(String token, long round, long revision, String componentsJson)
            throws IOException, BusinessException {
        List<Component> components = json.readValue(componentsJson, new TypeReference<List<Component>>() {});
        return configure(token, round, revision, components);
    }

    public View configure(String token, long round, long revision, List<Component> components)
            throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_CONFIGURE", token, Map.of(
                "roundId", round, "revision", revision, "components", components));
        return json.treeToValue(r.payload(), View.class);
    }

    public View save(String token, long round, long revision, String rowsJson)
            throws IOException, BusinessException {
        List<DraftRow> rows = json.readValue(rowsJson, new TypeReference<List<DraftRow>>() {});
        return save(token, round, revision, rows);
    }

    public View save(String token, long round, long revision, List<DraftRow> rows)
            throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_SAVE", token, Map.of(
                "roundId", round, "revision", revision, "rows", rows));
        return json.treeToValue(r.payload(), View.class);
    }

    public View preview(String token, long round) throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_PREVIEW", token, Map.of("roundId", round));
        return json.treeToValue(r.payload(), View.class);
    }

    public View submit(String token, long round, long revision) throws IOException, BusinessException {
        Response r = sendOrThrow("GRADE_SUBMIT", token, Map.of("roundId", round, "revision", revision));
        return json.treeToValue(r.payload(), View.class);
    }

    private Response sendOrThrow(String action, String token, Object payload) throws IOException, BusinessException {
        Response r = client.send(action, token == null ? "" : token, payload);
        if (!r.success()) {
            throw new BusinessException(r.message() == null || r.message().isBlank() ? "Lỗi xử lý điểm." : r.message());
        }
        return r;
    }

    @Override
    public void close() {
        client.close();
    }
}
