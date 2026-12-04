package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import vn.quanlythuctap.api.SocketClient;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketResponse;
import vn.quanlythuctap.server.model.WorkflowStore;

/** Real TCP Socket integration test harness spinning up UnifiedSocketServer on an ephemeral port. */
public final class ApiSmokeSupport implements AutoCloseable {
    public record Reply(int statusCode, JsonNode data, String message, byte[] fileBytes, String fileName, String contentType) {
        public String body() throws IOException {
            if (fileBytes != null && fileBytes.length > 0 && contentType != null && contentType.contains("json")) {
                return new String(fileBytes, StandardCharsets.UTF_8);
            }
            if (statusCode >= 200 && statusCode < 300) {
                return data == null || data.isNull() ? "" : SocketProtocol.JSON.writeValueAsString(data);
            }
            return SocketProtocol.JSON.writeValueAsString(Map.of("message", message == null ? "" : message));
        }
    }

    public final ServerRuntime runtime;
    public final UnifiedSocketServer server;
    public final SocketClient client;
    private final ObjectMapper json = SocketProtocol.createMapper();

    public ApiSmokeSupport() throws Exception {
        this("demo");
    }

    public ApiSmokeSupport(String mode) throws Exception {
        this(mode, null);
    }

    public ApiSmokeSupport(String mode, WorkflowStore customStore) throws Exception {
        ServerConfig base = ServerConfig.load(new String[]{"127.0.0.1", "0"});
        ServerConfig config = new ServerConfig(
                mode, "127.0.0.1", 0,
                base.jdbcUrl(), base.jdbcUser(), base.jdbcPassword(),
                base.maxWorkers(), base.queueCapacity(), base.socketTimeoutMs());
        this.runtime = new ServerRuntime(config, customStore);
        this.server = new UnifiedSocketServer(config, runtime.dispatcher);
        this.client = new SocketClient("127.0.0.1", server.port());
    }

    public int port() { return server.port(); }

    public JsonNode ping() throws Exception {
        SocketResponse resp = client.call("PING", null, Map.of(), null).response();
        check(resp.ok() && resp.code() == 200, "PING failed: " + resp.message());
        return resp.data();
    }

    public String upload(String path, String token, String category) throws Exception {
        return uploadBytes(path, token, category, "minh-chung.txt",
                "Minh chung nghiep vu".getBytes(StandardCharsets.UTF_8));
    }

    public String uploadBytes(String path, String token, String category, String fileName, byte[] bytes) throws Exception {
        SocketResponse resp = client.upload(normalizeResource(path), cleanToken(token),
                Map.of("category", category), fileName, "application/octet-stream", bytes).response();
        check(resp.ok() && resp.code() == 200, "Upload failed (" + resp.code() + "): " + resp.message());
        return "asset:" + resp.data().path("id").asText();
    }

    public byte[] download(String path, String token) throws Exception {
        SocketResponse.Frame frame = client.download(normalizeResource(path), cleanToken(token));
        check(frame.response().ok() && frame.response().code() == 200,
                "Download failed (" + frame.response().code() + "): " + frame.response().message());
        return frame.safeFileBytes();
    }

    public String login(String user) throws Exception {
        return post("/api/auth/login", null, Map.of("username", user, "password", "Demo@12345")).path("token").asText();
    }

    public JsonNode get(String path, String token) throws Exception { return expect("GET", path, token, null, 200); }
    public JsonNode post(String path, String token, Object body) throws Exception { return expect("POST", path, token, body, 200); }
    public JsonNode put(String path, String token, Object body) throws Exception { return expect("PUT", path, token, body, 200); }

    public Reply request(String method, String path, String token, Object body) throws Exception {
        Object payload = null;
        if (body != null) {
            if (body instanceof String text) {
                if (!text.isBlank()) {
                    try { payload = json.readTree(text); }
                    catch (Exception malformed) { return new Reply(400, json.nullNode(), "Dữ liệu JSON không hợp lệ.", null, null, null); }
                }
            } else {
                payload = body;
            }
        }
        String op = switch (method.toUpperCase()) {
            case "GET", "READ" -> "READ";
            case "POST", "CREATE" -> "CREATE";
            case "PUT", "UPDATE" -> "UPDATE";
            case "DELETE", "REMOVE" -> "DELETE";
            default -> method;
        };
        SocketResponse.Frame frame = client.command(op, normalizeResource(path), cleanToken(token), null, payload);
        SocketResponse r = frame.response();
        JsonNode data = r.data();
        if ((data == null || data.isNull()) && frame.safeFileBytes().length > 0
                && r.contentType() != null && r.contentType().contains("json")) {
            data = json.readTree(frame.safeFileBytes());
        }
        return new Reply(r.code(), data == null ? json.nullNode() : data, r.message(),
                frame.safeFileBytes(), r.fileName(), r.contentType());
    }

    public JsonNode expect(String method, String path, String token, Object body, int expected) throws Exception {
        Reply reply = request(method, path, token, body);
        check(reply.statusCode() == expected,
                method + " " + path + " expected " + expected + ", got " + reply.statusCode() + ": " + reply.message());
        return reply.data();
    }

    private static String normalizeResource(String raw) {
        if (raw == null) return "/";
        String s = raw.trim();
        int apiIdx = s.indexOf("/api");
        if (apiIdx > 0 && s.startsWith("http")) {
            s = s.substring(apiIdx);
        }
        return s;
    }

    private static String cleanToken(String token) {
        if (token == null) return null;
        String trimmed = token.trim();
        return trimmed.startsWith("Bearer ") ? trimmed.substring(7).trim() : trimmed;
    }

    public static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @Override
    public void close() throws IOException {
        server.close();
    }
}
