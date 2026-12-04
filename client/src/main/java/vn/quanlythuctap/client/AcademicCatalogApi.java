package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import vn.quanlythuctap.api.SocketClient;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketResponse;

/** Pure TCP Socket adapter for Academic Catalog, Course Classes, and Class Roster screens. */
final class AcademicCatalogApi {
    private final SocketClient socket;

    AcademicCatalogApi(String host, int port) {
        this(new SocketClient(host, port));
    }

    AcademicCatalogApi(SocketClient socket) {
        this.socket = socket;
    }

    List<JsonNode> list(String resource, String token) throws IOException {
        JsonNode response = send("READ", "/api/" + resource, token, null, null);
        var result = new ArrayList<JsonNode>();
        if (response != null) response.forEach(result::add);
        return result;
    }

    JsonNode save(String resource, Long id, String token, Map<String, Object> values) throws IOException {
        String path = "/api/" + resource + (id == null ? "" : "/" + id);
        return send(id == null ? "CREATE" : "UPDATE", path, token, null, values);
    }

    JsonNode changeStatus(String resource, long id, String token, String status) throws IOException {
        return send("UPDATE", "/api/" + resource + "/" + id + "/status", token, null, Map.of("status", status));
    }

    List<JsonNode> listCourseClasses(String token, Map<String, String> filters) throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        if (filters != null) {
            for (var entry : filters.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isBlank()) {
                    query.put(entry.getKey(), entry.getValue().trim());
                }
            }
        }
        JsonNode response = send("READ", "/api/lop-hoc-phan", token, query, null);
        var result = new ArrayList<JsonNode>();
        if (response != null) response.forEach(result::add);
        return result;
    }

    JsonNode assignTeacher(long id, String token, Long teacherId) throws IOException {
        return send("UPDATE", "/api/lop-hoc-phan/" + id + "/giang-vien", token, null,
                Collections.singletonMap("giangVienId", teacherId));
    }

    List<JsonNode> listClassStudents(long classId, String token, boolean includeWithdrawn) throws IOException {
        Map<String, String> query = includeWithdrawn ? Map.of("includeDaRut", "true") : Map.of();
        JsonNode response = send("READ", "/api/lop-hoc-phan/" + classId + "/sinh-vien", token, query, null);
        var result = new ArrayList<JsonNode>();
        if (response != null) response.forEach(result::add);
        return result;
    }

    JsonNode addClassStudents(long classId, String token, List<String> studentCodes) throws IOException {
        return send("CREATE", "/api/lop-hoc-phan/" + classId + "/sinh-vien", token, null, studentCodes);
    }

    JsonNode changeClassStudentStatus(long classId, long studentId, String token, String status) throws IOException {
        return send("UPDATE", "/api/lop-hoc-phan/" + classId + "/sinh-vien/" + studentId + "/status",
                token, null, Map.of("status", status));
    }

    private JsonNode send(String operation, String resource, String token,
                          Map<String, String> query, Object body) throws IOException {
        SocketResponse response;
        try {
            response = socket.command(operation, resource, token, query, body).response();
        } catch (IOException e) {
            throw new IOException("Không kết nối được TCP Socket Server tại " + socket.endpoint()
                    + ". Hãy kiểm tra server đã khởi động chưa.", e);
        }
        if (!response.ok()) {
            throw new IOException("Lỗi Socket (" + response.code() + "): " + response.message());
        }
        return response.data() == null ? SocketProtocol.JSON.nullNode() : response.data();
    }
}
