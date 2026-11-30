package vn.quanlythuctap.modules.hocvu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

public final class HocVuSocketClient implements Closeable {
    private final Socket socket;
    private final BufferedReader reader;
    private final BufferedWriter writer;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    public HocVuSocketClient(String host, int port) throws IOException {
        socket = new Socket(host, port);
        reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
    }

    public synchronized JsonNode request(String action, String entity, Long id, Object data) throws IOException {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("action", action);
        request.put("entity", entity);
        if (id != null) request.put("id", id);
        if (data != null) request.put("data", data);

        writer.write(objectMapper.writeValueAsString(request));
        writer.newLine();
        writer.flush();
        String responseLine = reader.readLine();
        if (responseLine == null) throw new IOException("Socket server đã đóng kết nối.");
        JsonNode response = objectMapper.readTree(responseLine);
        if (!response.path("success").asBoolean()) {
            throw new IOException(response.path("error").asText("Yêu cầu socket thất bại."));
        }
        return response.get("data");
    }

    public boolean isClosed() {
        return socket.isClosed();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
