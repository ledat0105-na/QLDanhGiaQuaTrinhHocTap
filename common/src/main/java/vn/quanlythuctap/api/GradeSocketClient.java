package vn.quanlythuctap.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.quanlythuctap.api.GradeTypes.*;
import vn.quanlythuctap.api.InternshipTypes.*;

/** Unified TCP Socket client for HAI-01..03 talking to the central UnifiedSocketServer. */
public final class GradeSocketClient {
    private final SocketClient client;

    public GradeSocketClient(String host, int port) {
        this.client = new SocketClient(host, port);
    }

    public GradeSocketClient(SocketClient client) {
        this.client = client;
    }

    public JsonNode request(String action, String token, String... fields) throws IOException, BusinessException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("haiAction", action == null ? "" : action);
        String[] safeFields = fields == null ? new String[0] : fields;
        SocketResponse response = client.call("GRADES." + (action == null ? "" : action), token, params, safeFields).response();
        if (!response.ok()) {
            throw new BusinessException(response.message());
        }
        return response.data();
    }

    public Session login(String username, char[] password) throws IOException, BusinessException {
        try {
            JsonNode data = request("LOGIN", "", username, password == null ? "" : new String(password));
            return SocketProtocol.JSON.treeToValue(data, Session.class);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public void logout(String token) throws IOException, BusinessException {
        request("LOGOUT", token);
    }

    public List<Group> groups(String token) throws IOException, BusinessException {
        JsonNode data = request("GROUPS", token);
        return SocketProtocol.JSON.convertValue(data, new TypeReference<List<Group>>() {});
    }

    public View view(String token, long round) throws IOException, BusinessException {
        JsonNode data = request("VIEW", token, Long.toString(round));
        return SocketProtocol.JSON.treeToValue(data, View.class);
    }

    public View configure(String token, long round, long revision, String json) throws IOException, BusinessException {
        JsonNode data = request("CONFIGURE", token, Long.toString(round), Long.toString(revision), json);
        return SocketProtocol.JSON.treeToValue(data, View.class);
    }

    public View save(String token, long round, long revision, String json) throws IOException, BusinessException {
        JsonNode data = request("SAVE", token, Long.toString(round), Long.toString(revision), json);
        return SocketProtocol.JSON.treeToValue(data, View.class);
    }

    public View preview(String token, long round) throws IOException, BusinessException {
        JsonNode data = request("PREVIEW", token, Long.toString(round));
        return SocketProtocol.JSON.treeToValue(data, View.class);
    }

    public View submit(String token, long round, long revision) throws IOException, BusinessException {
        JsonNode data = request("SUBMIT", token, Long.toString(round), Long.toString(revision));
        return SocketProtocol.JSON.treeToValue(data, View.class);
    }
}
