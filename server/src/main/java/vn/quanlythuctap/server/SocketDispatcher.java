package vn.quanlythuctap.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.quanlythuctap.api.*;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.GradeTypes.Component;
import vn.quanlythuctap.api.GradeTypes.DraftRow;
import vn.quanlythuctap.api.InternshipTypes.*;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.socket.*;

/**
 * Central TCP Socket request dispatcher routing all modules:
 * - PING (health/status check)
 * - INTERNSHIP.* (Swing main internship workflows)
 * - DOCUMENTS.* (VB-01..03 document versions, 3-party signing, stamp/issue/receive)
 * - GRADES.* (HAI-01..03 internship grading)
 * - COMMAND (all 13 @SocketEndpoint domain controllers, including binary file upload/download)
 */
public final class SocketDispatcher {
    private static final Logger LOG = LoggerFactory.getLogger(SocketDispatcher.class);

    private record Route(String operation, String template, Pattern pattern,
                         List<String> variables, Object endpoint, Method method) {}

    private final String mode;
    private final ObjectMapper json;
    private final InternshipController auth;
    private final DocumentService documents;
    private final GradeService grades;
    private final List<Route> routes;

    public SocketDispatcher(String mode, ObjectMapper json, InternshipController auth,
                            DocumentService documents, GradeService grades, List<Object> endpoints) {
        this.mode = mode;
        this.json = json;
        this.auth = auth;
        this.documents = documents;
        this.grades = grades;
        this.routes = discover(endpoints);
    }

    public int routeCount() { return routes.size(); }

    public SocketResponse.Frame dispatch(SocketRequest.Frame frame, int activeClientCount) {
        SocketRequest request = frame.request();
        String requestId = request.requestId();
        String action = request.action().trim();
        try {
            if ("PING".equals(action)) {
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("status", "UP");
                info.put("mode", mode);
                info.put("protocolVersion", SocketProtocol.VERSION);
                info.put("activeClients", activeClientCount);
                info.put("routes", routes.size());
                info.put("timestamp", Instant.now().toString());
                return ok(requestId, info);
            }
            if (action.startsWith("INTERNSHIP.")) {
                Object result = dispatchInternship(action.substring("INTERNSHIP.".length()), request);
                return ok(requestId, result);
            }
            if (action.startsWith("DOCUMENTS.")) {
                Object result = dispatchDocuments(action.substring("DOCUMENTS.".length()), request);
                return ok(requestId, result);
            }
            if (action.startsWith("GRADES.")) {
                Object result = dispatchGrades(action.substring("GRADES.".length()), request);
                return ok(requestId, result);
            }
            if ("COMMAND".equals(action)) {
                return dispatchCommand(frame);
            }
            return error(requestId, 400, "BAD_REQUEST", "Lệnh Socket không được hỗ trợ: " + action);
        } catch (Throwable thrown) {
            return mapException(requestId, unwrap(thrown));
        }
    }

    private Object dispatchInternship(String op, SocketRequest request) throws Exception {
        String token = request.token();
        JsonNode payload = request.payload();
        return switch (op) {
            case "LOGIN" -> {
                if (payload == null || !payload.isObject())
                    throw new BusinessException("Thông tin đăng nhập không hợp lệ.");
                String username = payload.path("username").asText(null);
                String password = payload.path("password").asText(null);
                if (password == null) throw new BusinessException("Thông tin đăng nhập không hợp lệ.");
                char[] secret = password.toCharArray();
                try { yield auth.login(username, secret); }
                finally { Arrays.fill(secret, '\0'); }
            }
            case "LOGOUT" -> { auth.logout(token); yield null; }
            case "ROUNDS" -> auth.rounds(token);
            case "ORGANISATIONS" -> auth.organisations(token);
            case "DOSSIERS" -> auth.dossiers(token);
            case "SUBMIT" -> {
                if (payload == null || !payload.isObject())
                    throw new BusinessException("Thiếu thông tin nộp hồ sơ.");
                auth.submit(token, payload.path("roundId").asLong(0), payload.path("organisationId").asLong(-1),
                        payload.path("position").asText(null), payload.path("description").asText(""));
                yield null;
            }
            case "DECIDE" -> {
                if (payload == null || !payload.isObject())
                    throw new BusinessException("Thiếu thông tin duyệt hồ sơ.");
                auth.decide(token, payload.path("dossierId").asLong(0), payload.path("approve").asBoolean(false),
                        payload.path("reason").asText(""));
                yield null;
            }
            case "PLAN_ROUNDS" -> auth.planRounds(token);
            case "DEPARTMENTS" -> auth.departments(token);
            case "STUDENTS" -> auth.students(token, parseLongParam(request, "departmentId", 0));
            case "ELIGIBILITY" -> auth.eligibility(token, parseLongParam(request, "roundId", 0));
            case "CREATE_PLAN_ROUND" -> {
                RoundDraft draft = payload == null || payload.isNull() ? null
                        : json.treeToValue(payload, RoundDraft.class);
                yield auth.createPlanRound(token, draft);
            }
            case "CHANGE_PLAN_ROUND_STATUS" -> {
                if (payload == null || !payload.isObject())
                    throw new BusinessException("Đợt hoặc trạng thái không hợp lệ.");
                yield auth.changePlanRoundStatus(token, payload.path("roundId").asLong(0),
                        payload.path("status").asText(null));
            }
            case "SAVE_ELIGIBILITY" -> {
                long roundId = parseLongParam(request, "roundId", 0);
                EligibilityDraft draft = payload == null || payload.isNull() ? null
                        : json.treeToValue(payload, EligibilityDraft.class);
                yield auth.saveEligibility(token, roundId, draft);
            }
            default -> throw new BusinessException("Lệnh thực tập không được hỗ trợ: " + op);
        };
    }

    private Object dispatchDocuments(String subAction, SocketRequest request) throws Exception {
        String[] f = extractStringFields(request, 10);
        if ("LOGIN".equals(subAction)) {
            requireFieldCount(f, 2);
            char[] secret = f[1].toCharArray();
            try { return auth.login(f[0], secret); }
            finally { Arrays.fill(secret, '\0'); }
        }
        Session actor = auth.currentSession(request.token());
        return switch (subAction) {
            case "LOGOUT" -> { requireFieldCount(f, 0); auth.logout(request.token()); yield null; }
            case "DOSSIERS" -> { requireFieldCount(f, 0); yield documents.dossiers(actor); }
            case "TEMPLATES" -> { requireFieldCount(f, 0); yield documents.templates(); }
            case "VERSIONS" -> { requireFieldCount(f, 1); yield documents.versions(actor, parseLongField(f[0])); }
            case "CREATE" -> {
                if (f.length != 7 && f.length != 9) {
                    throw new BusinessException("Thiếu hoặc thừa trường dữ liệu tạo văn bản.");
                }
                int copies = f.length == 9 && !f[7].isBlank() ? parseIntField(f[7]) : 1;
                String appendices = f.length == 9 ? f[8] : "";
                yield documents.create(actor, parseLongField(f[0]),
                        new Draft(f[1], f[2], f[3], f[4], f[5], f[6], copies, appendices));
            }
            case "SUBMIT", "SIGN", "CHECK_ADMIN", "RETURN", "STAMP", "ISSUE", "RECEIVE" -> {
                requireFieldCount(f, 4);
                yield documents.act(actor, parseLongField(f[0]), f[1], parseIntField(f[2]), subAction, f[3]);
            }
            default -> throw new BusinessException("Lệnh Socket văn bản không được hỗ trợ.");
        };
    }

    private Object dispatchGrades(String subAction, SocketRequest request) throws Exception {
        String[] f = extractStringFields(request, 8);
        if ("LOGIN".equals(subAction)) {
            requireFieldCount(f, 2);
            char[] secret = f[1].toCharArray();
            try { return auth.login(f[0], secret); }
            finally { Arrays.fill(secret, '\0'); }
        }
        Session actor = auth.currentSession(request.token());
        return switch (subAction) {
            case "LOGOUT" -> { requireFieldCount(f, 0); auth.logout(request.token()); yield null; }
            case "GROUPS" -> { requireFieldCount(f, 0); yield grades.groups(actor); }
            case "VIEW" -> { requireFieldCount(f, 1); yield grades.view(actor, parseLongField(f[0])); }
            case "PREVIEW" -> { requireFieldCount(f, 1); yield grades.preview(actor, parseLongField(f[0])); }
            case "SUBMIT" -> {
                requireFieldCount(f, 2);
                yield grades.submit(actor, parseLongField(f[0]), parseLongField(f[1]));
            }
            case "CONFIGURE" -> {
                requireFieldCount(f, 3);
                List<Component> components = json.readValue(f[2], new TypeReference<List<Component>>() {});
                yield grades.configure(actor, parseLongField(f[0]), parseLongField(f[1]), components);
            }
            case "SAVE" -> {
                requireFieldCount(f, 3);
                List<DraftRow> rows = json.readValue(f[2], new TypeReference<List<DraftRow>>() {});
                yield grades.save(actor, parseLongField(f[0]), parseLongField(f[1]), rows);
            }
            default -> throw new BusinessException("Lệnh Socket nhập điểm không được hỗ trợ.");
        };
    }

    private SocketResponse.Frame dispatchCommand(SocketRequest.Frame frame) throws Exception {
        SocketRequest request = frame.request();
        Map<String, String> params = request.params() == null ? Map.of() : request.params();
        String operation = normalizeOperation(params.get("operation"));
        String rawResource = params.get("resource");
        if (operation == null || rawResource == null || rawResource.isBlank()) {
            throw SocketFailure.badRequest("Thiếu thao tác (operation) hoặc tài nguyên (resource).");
        }
        String path = rawResource.trim();
        Map<String, String> queryParams = new LinkedHashMap<>(params);
        queryParams.remove("operation");
        queryParams.remove("resource");
        int qIndex = path.indexOf('?');
        if (qIndex >= 0) {
            String queryString = path.substring(qIndex + 1);
            path = path.substring(0, qIndex);
            parseQueryString(queryString, queryParams);
        }
        path = normalizePath(path);

        for (Route route : routes) {
            if (!route.operation().equals(operation)) continue;
            Matcher matcher = route.pattern().matcher(path);
            if (!matcher.matches()) continue;
            Object result = invokeRoute(route, frame, matcher, queryParams);
            if (result instanceof SocketFileDownload download) {
                SocketResponse response = SocketResponse.file(request.requestId(),
                        download.fileName(), download.contentType());
                return new SocketResponse.Frame(response, download.bytes());
            }
            return ok(request.requestId(), result);
        }
        throw SocketFailure.notFound("Không tìm thấy thao tác Socket cho " + operation + " " + path + ".");
    }

    private Object invokeRoute(Route route, SocketRequest.Frame frame, Matcher matcher,
                               Map<String, String> queryParams) throws Exception {
        SocketRequest request = frame.request();
        Map<String, String> pathVars = new LinkedHashMap<>();
        for (int i = 0; i < route.variables().size(); i++) {
            pathVars.put(route.variables().get(i),
                    URLDecoder.decode(matcher.group(i + 1), StandardCharsets.UTF_8));
        }

        Parameter[] parameters = route.method().getParameters();
        Object[] args = new Object[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            Parameter p = parameters[i];
            if (p.isAnnotationPresent(SocketToken.class)) {
                args[i] = request.token();
            } else if (p.isAnnotationPresent(SocketPath.class)) {
                SocketPath ann = p.getAnnotation(SocketPath.class);
                String key = ann.value().isBlank() ? p.getName() : ann.value();
                String raw = pathVars.get(key);
                if (raw == null) throw SocketFailure.badRequest("Thiếu tham số đường dẫn: " + key);
                args[i] = convertScalar(raw, p.getType());
            } else if (p.isAnnotationPresent(SocketParam.class)) {
                SocketParam ann = p.getAnnotation(SocketParam.class);
                String key = ann.value().isBlank() ? p.getName() : ann.value();
                String raw = queryParams.get(key);
                if ((raw == null || raw.isBlank()) && !ann.defaultValue().isEmpty()) {
                    raw = ann.defaultValue();
                }
                if (raw == null) {
                    if (ann.required() && ann.defaultValue().isEmpty()) {
                        throw SocketFailure.badRequest("Thiếu tham số bắt buộc: " + key);
                    }
                    args[i] = null;
                } else {
                    args[i] = convertScalar(raw, p.getType());
                }
            } else if (p.getType() == SocketFileUpload.class) {
                args[i] = new SocketFileUpload(request.fileName(), request.contentType(), frame.safeFileBytes());
            } else if (p.isAnnotationPresent(SocketBody.class)) {
                SocketBody ann = p.getAnnotation(SocketBody.class);
                JsonNode payload = request.payload();
                if (payload == null || payload.isNull()) {
                    if (ann.required()) {
                        throw SocketFailure.badRequest("Thiếu dữ liệu yêu cầu (payload).");
                    }
                    args[i] = null;
                } else {
                    args[i] = json.convertValue(payload, json.constructType(p.getParameterizedType()));
                }
            } else {
                throw new IllegalStateException("Tham số chưa được gắn annotation Socket: " + p);
            }
        }
        try {
            return route.method().invoke(route.endpoint(), args);
        } catch (InvocationTargetException e) {
            Throwable cause = unwrap(e);
            if (cause instanceof Exception ex) throw ex;
            throw new RuntimeException(cause);
        }
    }

    private Object convertScalar(String value, Class<?> type) {
        try {
            if (type == String.class) return value;
            if (type == long.class || type == Long.class) return Long.valueOf(value.trim());
            if (type == int.class || type == Integer.class) return Integer.valueOf(value.trim());
            if (type == boolean.class || type == Boolean.class) return Boolean.valueOf(value.trim());
            if (type == java.math.BigDecimal.class) return new java.math.BigDecimal(value.trim());
            return json.convertValue(value, type);
        } catch (IllegalArgumentException e) {
            throw SocketFailure.badRequest("Giá trị tham số không hợp lệ: " + value);
        }
    }

    private SocketResponse.Frame mapException(String requestId, Throwable cause) {
        if (cause instanceof SocketFailure failure) {
            return error(requestId, failure.code(), failure.status(), failure.getMessage());
        }
        if (cause instanceof BusinessException e) {
            return error(requestId, 400, "BAD_REQUEST", e.getMessage());
        }
        if (cause instanceof ConflictException e) {
            return error(requestId, 409, "CONFLICT", e.getMessage());
        }
        if (cause instanceof IllegalArgumentException || cause instanceof JsonProcessingException) {
            String message = cause instanceof JsonProcessingException
                    ? "Dữ liệu JSON không hợp lệ hoặc sai định dạng ngày (yyyy-MM-dd)."
                    : cause.getMessage();
            return error(requestId, 400, "BAD_REQUEST", message);
        }
        if (cause instanceof SQLException e) {
            LOG.error("Lỗi thao tác MySQL cho request {}", requestId, e);
            return error(requestId, 503, "SERVICE_UNAVAILABLE",
                    "Không thể truy cập cơ sở dữ liệu. Kiểm tra MySQL và cấu hình kết nối.");
        }
        LOG.error("Lỗi hệ thống chưa dự kiến cho request {}", requestId, cause);
        return error(requestId, 500, "INTERNAL_ERROR",
                "Đã xảy ra lỗi khi xử lý yêu cầu. Dữ liệu chưa được xác nhận là đã lưu; vui lòng thử lại.");
    }

    private SocketResponse.Frame ok(String requestId, Object result) {
        JsonNode data = result == null ? json.nullNode() : json.valueToTree(result);
        return new SocketResponse.Frame(SocketResponse.ok(requestId, "OK", data), null);
    }

    private SocketResponse.Frame error(String requestId, int code, String status, String message) {
        return new SocketResponse.Frame(SocketResponse.error(requestId, code, status, message), null);
    }

    private static List<Route> discover(List<Object> endpoints) {
        List<Route> discovered = new ArrayList<>();
        for (Object endpoint : endpoints) {
            Class<?> type = endpoint.getClass();
            SocketEndpoint base = type.getAnnotation(SocketEndpoint.class);
            if (base == null) continue;
            String prefix = base.value();
            for (Method method : type.getMethods()) {
                SocketRoute mapping = method.getAnnotation(SocketRoute.class);
                if (mapping == null) continue;
                String full = joinPaths(prefix, mapping.value());
                List<String> vars = new ArrayList<>();
                Matcher m = Pattern.compile("\\{([^}/]+)}").matcher(full);
                StringBuilder regex = new StringBuilder("^");
                int cursor = 0;
                while (m.find()) {
                    regex.append(Pattern.quote(full.substring(cursor, m.start()))).append("([^/]+)");
                    vars.add(m.group(1));
                    cursor = m.end();
                }
                regex.append(Pattern.quote(full.substring(cursor))).append("$");
                discovered.add(new Route(mapping.operation().toUpperCase(Locale.ROOT), full,
                        Pattern.compile(regex.toString()), List.copyOf(vars), endpoint, method));
            }
        }
        // Specific static paths before parameterized paths
        discovered.sort(Comparator.comparingInt((Route r) -> r.variables().size())
                .thenComparing(r -> -r.template().length()));
        return List.copyOf(discovered);
    }

    private static String normalizeOperation(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "READ", "GET" -> "READ";
            case "CREATE", "POST" -> "CREATE";
            case "UPDATE", "PUT" -> "UPDATE";
            case "DELETE", "REMOVE" -> "DELETE";
            default -> null;
        };
    }

    private static String joinPaths(String a, String b) {
        String combined = (a == null ? "" : a) + "/" + (b == null ? "" : b);
        return normalizePath(combined);
    }

    private static String normalizePath(String raw) {
        String cleaned = "/" + raw.replaceAll("^/+|/+$", "");
        cleaned = cleaned.replaceAll("/{2,}", "/");
        return cleaned.isEmpty() ? "/" : cleaned;
    }

    private static void parseQueryString(String query, Map<String, String> out) {
        if (query == null || query.isBlank()) return;
        for (String pair : query.split("&")) {
            if (pair.isBlank()) continue;
            int eq = pair.indexOf('=');
            String k = URLDecoder.decode(eq >= 0 ? pair.substring(0, eq) : pair, StandardCharsets.UTF_8);
            String v = eq >= 0 ? URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8) : "";
            out.putIfAbsent(k, v);
        }
    }

    private static String[] extractStringFields(SocketRequest request, int maxCount) throws BusinessException {
        JsonNode payload = request.payload();
        if (payload == null || payload.isNull()) return new String[0];
        if (!payload.isArray() || payload.size() > maxCount) {
            throw new BusinessException("Số trường dữ liệu không hợp lệ.");
        }
        String[] result = new String[payload.size()];
        for (int i = 0; i < payload.size(); i++) {
            String v = payload.get(i).isNull() ? "" : payload.get(i).asText("");
            if (v.getBytes(StandardCharsets.UTF_8).length > 200_000) {
                throw new BusinessException("Trường dữ liệu vượt giới hạn cho phép.");
            }
            result[i] = v;
        }
        return result;
    }

    private static void requireFieldCount(String[] fields, int expected) throws BusinessException {
        if (fields.length != expected) throw new BusinessException("Thiếu hoặc thừa trường dữ liệu.");
    }

    private static long parseLongParam(SocketRequest request, String key, long fallback) throws BusinessException {
        if (request.params() == null || !request.params().containsKey(key)) return fallback;
        return parseLongField(request.params().get(key));
    }

    private static long parseLongField(String raw) throws BusinessException {
        try { return Long.parseLong(raw.trim()); }
        catch (Exception e) { throw new BusinessException("Giá trị số nguyên không hợp lệ: " + raw); }
    }

    private static int parseIntField(String raw) throws BusinessException {
        try { return Integer.parseInt(raw.trim()); }
        catch (Exception e) { throw new BusinessException("Giá trị số nguyên không hợp lệ: " + raw); }
    }

    private static Throwable unwrap(Throwable t) {
        Throwable cur = t;
        while ((cur instanceof InvocationTargetException || cur instanceof java.util.concurrent.ExecutionException)
                && cur.getCause() != null) {
            cur = cur.getCause();
        }
        return cur;
    }
}
