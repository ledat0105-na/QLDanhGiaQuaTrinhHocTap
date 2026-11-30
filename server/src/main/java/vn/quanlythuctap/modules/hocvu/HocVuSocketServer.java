package vn.quanlythuctap.modules.hocvu;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.web.server.ResponseStatusException;

public final class HocVuSocketServer implements AutoCloseable {
    private static final int DEFAULT_PORT = 5050;

    private final int port;
    private final HocVuStore store;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final ExecutorService clients = Executors.newFixedThreadPool(20);
    private volatile ServerSocket serverSocket;

    public HocVuSocketServer(HocVuStore store, int port) {
        this.store = store;
        this.port = port;
    }

    public void serve() throws IOException {
        if (serverSocket == null) start();
        while (!serverSocket.isClosed()) {
            try {
                Socket client = serverSocket.accept();
                clients.execute(() -> serveClient(client));
            } catch (IOException exception) {
                if (!serverSocket.isClosed()) throw exception;
            }
        }
    }

    public synchronized void start() throws IOException {
        if (serverSocket != null) throw new IllegalStateException("Socket server đã được khởi động.");
        serverSocket = new ServerSocket();
        serverSocket.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port));
        System.out.println("Học vụ socket server đang chạy tại "
            + serverSocket.getInetAddress().getHostAddress() + ":" + serverSocket.getLocalPort());
    }

    public int getLocalPort() {
        if (serverSocket == null || !serverSocket.isBound()) {
            throw new IllegalStateException("Socket server chưa được khởi động.");
        }
        return serverSocket.getLocalPort();
    }

    private void serveClient(Socket client) {
        try (client;
             BufferedReader reader = new BufferedReader(
                 new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter writer = new BufferedWriter(
                 new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                writer.write(handle(line));
                writer.newLine();
                writer.flush();
            }
        } catch (IOException exception) {
            System.err.println("Lỗi kết nối socket học vụ: " + exception.getMessage());
        }
    }

    private String handle(String line) {
        try {
            JsonNode request = objectMapper.readTree(line);
            if (request == null || !request.isObject()) {
                return serialize(new SocketResponse(false, null, "Yêu cầu phải là một đối tượng JSON."));
            }
            String action = requiredText(request, "action");
            String entity = requiredText(request, "entity");
            JsonNode data = request.get("data");
            Long id = request.hasNonNull("id") ? request.get("id").asLong() : null;
            Object result = switch (action) {
                case "list" -> list(entity);
                case "create" -> save(entity, null, data);
                case "update" -> save(entity, requiredId(id), data);
                case "delete" -> {
                    delete(entity, requiredId(id));
                    yield null;
                }
                default -> throw new IllegalArgumentException("Thao tác không được hỗ trợ: " + action);
            };
            return serialize(new SocketResponse(true, result, null));
        } catch (ResponseStatusException exception) {
            return serialize(new SocketResponse(false, null, exception.getReason()));
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            return serialize(new SocketResponse(false, null, exception.getMessage()));
        } catch (RuntimeException exception) {
            System.err.println("Lỗi xử lý yêu cầu socket học vụ: " + exception.getMessage());
            return serialize(new SocketResponse(false, null, "Không thể xử lý yêu cầu."));
        }
    }

    private Object list(String entity) {
        return switch (entity) {
            case "school-units" -> store.schoolUnits();
            case "internship-units" -> store.internshipUnits();
            case "accounts" -> store.accounts();
            case "roles" -> store.scopedRoles();
            case "students" -> store.students();
            default -> throw new IllegalArgumentException("Danh mục không được hỗ trợ: " + entity);
        };
    }

    private Object save(String entity, Long id, JsonNode data) {
        if (data == null || !data.isObject()) {
            throw new IllegalArgumentException("Trường data phải là một đối tượng JSON.");
        }
        return switch (entity) {
            case "school-units" ->
                store.saveSchoolUnit(id, convert(data, HocVuStore.SchoolUnitInput.class));
            case "internship-units" ->
                store.saveInternshipUnit(id, convert(data, HocVuStore.InternshipUnitInput.class));
            case "accounts" ->
                store.saveAccount(id, convert(data, HocVuStore.AccountInput.class));
            case "roles" ->
                store.saveScopedRole(id, convert(data, HocVuStore.ScopedRoleInput.class));
            case "students" ->
                store.saveStudent(id, convert(data, HocVuStore.StudentInput.class));
            default -> throw new IllegalArgumentException("Danh mục không được hỗ trợ: " + entity);
        };
    }

    private void delete(String entity, long id) {
        switch (entity) {
            case "school-units" -> store.deleteSchoolUnit(id);
            case "internship-units" -> store.deleteInternshipUnit(id);
            case "accounts" -> store.deleteAccount(id);
            case "roles" -> store.deleteScopedRole(id);
            case "students" -> store.deleteStudent(id);
            default -> throw new IllegalArgumentException("Danh mục không được hỗ trợ: " + entity);
        }
    }

    private <T> T convert(JsonNode data, Class<T> targetType) {
        try {
            return objectMapper.treeToValue(data, targetType);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Dữ liệu không đúng định dạng: " + exception.getOriginalMessage());
        }
    }

    private String requiredText(JsonNode request, String key) {
        JsonNode value = request.get(key);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw new IllegalArgumentException("Trường " + key + " là bắt buộc.");
        }
        return value.asText();
    }

    private long requiredId(Long id) {
        if (id == null || id < 1) throw new IllegalArgumentException("ID phải là số nguyên dương.");
        return id;
    }

    private String serialize(SocketResponse response) {
        try {
            return objectMapper.writeValueAsString(response);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Không thể tạo phản hồi socket.", exception);
        }
    }

    @Override
    public void close() throws IOException {
        if (serverSocket != null) serverSocket.close();
        clients.shutdownNow();
    }

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? DEFAULT_PORT : Integer.parseInt(args[0]);
        HocVuSocketServer server = new HocVuSocketServer(new HocVuStore(), port);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                server.close();
            } catch (IOException exception) {
                System.err.println("Không thể đóng socket server: " + exception.getMessage());
            }
        }));
        server.serve();
    }

    private record SocketResponse(boolean success, Object data, String error) {}
}
