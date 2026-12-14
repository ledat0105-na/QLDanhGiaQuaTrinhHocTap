package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Socket-backed API client for AcademicCatalogWindow, CourseClassWindow, and ClassRosterWindow.
 * Replaces legacy HTTP REST calls with UnifiedSocketClient while preserving existing UI contracts.
 */
final class AcademicCatalogApi {
    private final UnifiedSocketClient socket;

    AcademicCatalogApi(UnifiedSocketClient socket) {
        if (socket == null) {
            throw new IllegalArgumentException("UnifiedSocketClient không được null.");
        }
        this.socket = socket;
    }

    List<JsonNode> list(String resource, String token) throws IOException {
        JsonNode response = switch (resource) {
            case "giang-vien" -> send("TEACHER_LIST", token, Map.of());
            case "hoc-ky", "hoc-phan", "khoa" -> send("CATALOG_LIST", token, Map.of("resource", resource));
            default -> throw new IOException("Danh mục không được hỗ trợ: " + resource);
        };
        return toList(response);
    }

    JsonNode save(String resource, Long id, String token, Map<String, Object> values) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (values != null) payload.putAll(values);
        if (id != null) payload.put("id", id);

        if ("lop-hoc-phan".equals(resource)) {
            return send(id == null ? "COURSE_CLASS_CREATE" : "COURSE_CLASS_UPDATE", token, payload);
        }
        payload.put("resource", resource);
        return send(id == null ? "CATALOG_CREATE" : "CATALOG_UPDATE", token, payload);
    }

    JsonNode changeStatus(String resource, long id, String token, String status) throws IOException {
        if ("lop-hoc-phan".equals(resource)) {
            return send("COURSE_CLASS_CHANGE_STATUS", token, Map.of("id", id, "status", status));
        }
        return send("CATALOG_CHANGE_STATUS", token, Map.of("resource", resource, "id", id, "status", status));
    }

    List<JsonNode> listCourseClasses(String token, Map<String, String> filters) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (filters != null) {
            for (Map.Entry<String, String> entry : filters.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isBlank()) {
                    payload.put(entry.getKey(), entry.getValue().trim());
                }
            }
        }
        return toList(send("COURSE_CLASS_LIST", token, payload));
    }

    JsonNode assignTeacher(long id, String token, Long teacherId) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("giangVienId", teacherId);
        return send("COURSE_CLASS_ASSIGN_TEACHER", token, payload);
    }

    List<JsonNode> listClassStudents(long classId, String token, boolean includeWithdrawn) throws IOException {
        return toList(send("CLASS_ROSTER_LIST", token, Map.of(
                "classId", classId,
                "includeDaRut", includeWithdrawn
        )));
    }

    JsonNode addClassStudents(long classId, String token, List<String> studentCodes) throws IOException {
        return send("CLASS_ROSTER_ADD", token, Map.of(
                "classId", classId,
                "studentCodes", studentCodes == null ? Collections.emptyList() : studentCodes
        ));
    }

    JsonNode changeClassStudentStatus(long classId, long studentId, String token, String status) throws IOException {
        return send("CLASS_ROSTER_CHANGE_STATUS", token, Map.of(
                "classId", classId,
                "studentId", studentId,
                "status", status
        ));
    }

    List<JsonNode> listAccounts(String token) throws IOException {
        return toList(send("ACCOUNT_LIST", token, Map.of()));
    }

    JsonNode saveAccount(Long id, String token, Map<String, Object> values) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (values != null) payload.putAll(values);
        if (id != null) payload.put("id", id);
        return send(id == null ? "ACCOUNT_CREATE" : "ACCOUNT_UPDATE", token, payload);
    }

    List<JsonNode> listStudents(String token, String query, Long facultyId) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (query != null && !query.isBlank()) payload.put("q", query.trim());
        if (facultyId != null && facultyId > 0) payload.put("facultyId", facultyId);
        return toList(send("STUDENT_LIST", token, payload));
    }

    JsonNode saveStudent(Long id, String token, Map<String, Object> values) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (values != null) payload.putAll(values);
        if (id != null) payload.put("id", id);
        return send(id == null ? "STUDENT_CREATE" : "STUDENT_UPDATE", token, payload);
    }

    List<JsonNode> listManagedOrganisations(String token) throws IOException {
        return toList(send("MANAGED_ORGANISATIONS", token, Map.of()));
    }

    JsonNode adminResetPassword(long accountId, String token) throws IOException {
        return send("AUTH_ADMIN_RESET_PASSWORD", token, Map.of("accountId", accountId));
    }

    List<JsonNode> listLockedAccounts(String token) throws IOException {
        JsonNode resp = send("AUTH_LOCKED_LIST", token, Map.of());
        return toList(resp == null ? null : resp.path("items"));
    }

    JsonNode unlockAccount(String username, String remoteIp, String token) throws IOException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("username", username == null ? "" : username.trim());
        if (remoteIp != null && !remoteIp.isBlank()) {
            payload.put("remoteIp", remoteIp.trim());
        }
        return send("AUTH_UNLOCK_ACCOUNT", token, payload);
    }

    private JsonNode send(String action, String token, Object payload) throws IOException {
        try {
            Response response = socket.send(action, token, payload);
            return response.payload();
        } catch (BusinessException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    private static List<JsonNode> toList(JsonNode arrayNode) {
        var result = new ArrayList<JsonNode>();
        if (arrayNode != null && arrayNode.isArray()) {
            arrayNode.forEach(result::add);
        }
        return result;
    }
}
