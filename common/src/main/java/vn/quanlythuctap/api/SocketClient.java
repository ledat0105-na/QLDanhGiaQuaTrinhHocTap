package vn.quanlythuctap.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Pure java.net.Socket client communicating with the central UnifiedSocketServer. */
public final class SocketClient {
    public static final int CONNECT_TIMEOUT_MS = 5000;
    public static final int READ_TIMEOUT_MS = 20000;

    private final String host;
    private final int port;

    public SocketClient(String host, int port) {
        if (host == null || host.isBlank()) throw new IllegalArgumentException("Host không hợp lệ.");
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Cổng TCP phải từ 1 đến 65535.");
        this.host = host;
        this.port = port;
    }

    public String host() { return host; }
    public int port() { return port; }
    public String endpoint() { return host + ":" + port; }

    public SocketResponse.Frame send(SocketRequest request, byte[] fileBytes) throws IOException {
        try (Connection connection = connect()) {
            return connection.send(request, fileBytes);
        }
    }

    public SocketResponse.Frame call(String action, String token, Map<String, String> params, Object payload)
            throws IOException {
        JsonNode node = payload == null ? null : SocketProtocol.JSON.valueToTree(payload);
        SocketRequest req = new SocketRequest(UUID.randomUUID().toString(), action, token,
                params == null ? Map.of() : params, node, null, null);
        return send(req, null);
    }

    public SocketResponse.Frame command(String operation, String resource, String token,
                                        Map<String, String> queryParams, Object payload) throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("operation", operation);
        params.put("resource", resource);
        if (queryParams != null) params.putAll(queryParams);
        return call("COMMAND", token, params, payload);
    }

    public SocketResponse.Frame upload(String resource, String token, Map<String, String> queryParams,
                                       String fileName, String contentType, byte[] fileBytes) throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("operation", "CREATE");
        params.put("resource", resource);
        if (queryParams != null) params.putAll(queryParams);
        SocketRequest req = new SocketRequest(UUID.randomUUID().toString(), "COMMAND", token,
                params, null, fileName, contentType);
        return send(req, fileBytes);
    }

    public SocketResponse.Frame download(String resource, String token) throws IOException {
        return command("READ", resource, token, null, null);
    }

    public Connection connect() throws IOException {
        Socket socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        socket.setSoTimeout(READ_TIMEOUT_MS);
        return new Connection(socket);
    }

    /** Persistent TCP Socket connection allowing multiple sequential request/response frames. */
    public static final class Connection implements AutoCloseable {
        private final Socket socket;
        private final DataInputStream in;
        private final DataOutputStream out;

        private Connection(Socket socket) throws IOException {
            this.socket = socket;
            this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        }

        public synchronized SocketResponse.Frame send(SocketRequest request, byte[] fileBytes) throws IOException {
            try {
                SocketProtocol.writeRequest(out, request, fileBytes);
                SocketResponse.Frame reply = SocketProtocol.readResponse(in);
                if (!request.requestId().equals(reply.response().requestId())) {
                    throw new IOException("requestId phản hồi không khớp với yêu cầu.");
                }
                return reply;
            } catch (SocketTimeoutException e) {
                throw new IOException("Server không phản hồi trong thời gian quy định.", e);
            }
        }

        public SocketResponse.Frame call(String action, String token, Map<String, String> params, Object payload)
                throws IOException {
            JsonNode node = payload == null ? null : SocketProtocol.JSON.valueToTree(payload);
            SocketRequest req = new SocketRequest(UUID.randomUUID().toString(), action, token,
                    params == null ? Map.of() : params, node, null, null);
            return send(req, null);
        }

        public SocketResponse.Frame command(String operation, String resource, String token,
                                            Map<String, String> queryParams, Object payload) throws IOException {
            Map<String, String> params = new LinkedHashMap<>();
            params.put("operation", operation);
            params.put("resource", resource);
            if (queryParams != null) params.putAll(queryParams);
            return call("COMMAND", token, params, payload);
        }

        public boolean isOpen() {
            return !socket.isClosed() && socket.isConnected();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
