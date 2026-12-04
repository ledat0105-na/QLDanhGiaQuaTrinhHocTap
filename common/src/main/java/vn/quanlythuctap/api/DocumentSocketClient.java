package vn.quanlythuctap.api;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.quanlythuctap.api.DocumentTypes.*;
import vn.quanlythuctap.api.InternshipTypes.*;

/** Unified TCP Socket client for VB-01..03 talking to the central UnifiedSocketServer. */
public final class DocumentSocketClient {
    private final SocketClient client;

    public DocumentSocketClient(String host, int port) {
        this.client = new SocketClient(host, port);
    }

    public DocumentSocketClient(SocketClient client) {
        this.client = client;
    }

    public JsonNode request(String action, String token, String... fields) throws IOException, BusinessException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vbAction", action == null ? "" : action);
        String[] safeFields = fields == null ? new String[0] : fields;
        SocketResponse response = client.call("DOCUMENTS." + (action == null ? "" : action), token, params, safeFields).response();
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

    public Dossier[] dossiers(String token) throws IOException, BusinessException {
        JsonNode data = request("DOSSIERS", token);
        return data == null || data.isNull() ? new Dossier[0] : SocketProtocol.JSON.treeToValue(data, Dossier[].class);
    }

    public List<Template> templates(String token) throws IOException, BusinessException {
        JsonNode data = request("TEMPLATES", token);
        return SocketProtocol.JSON.convertValue(data, new TypeReference<List<Template>>() {});
    }

    public List<Version> versions(String token, long dossier) throws IOException, BusinessException {
        JsonNode data = request("VERSIONS", token, Long.toString(dossier));
        return SocketProtocol.JSON.convertValue(data, new TypeReference<List<Version>>() {});
    }

    public Version create(String token, long dossier, Draft d) throws IOException, BusinessException {
        String copies = d.copies() == null ? "1" : Integer.toString(d.copies());
        String appendices = d.appendices() == null ? "" : d.appendices();
        JsonNode data = request("CREATE", token, Long.toString(dossier), d.type(), d.title(), d.objectives(),
                d.content(), d.expectedResults(), d.recipient(), copies, appendices);
        return SocketProtocol.JSON.treeToValue(data, Version.class);
    }

    public Version act(String token, long dossier, String type, int revision, String action, String detail)
            throws IOException, BusinessException {
        JsonNode data = request(action, token, Long.toString(dossier), type, Integer.toString(revision), detail);
        return SocketProtocol.JSON.treeToValue(data, Version.class);
    }
}
