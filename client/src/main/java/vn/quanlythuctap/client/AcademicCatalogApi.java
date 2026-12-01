package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class AcademicCatalogApi {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String baseUrl;

    AcademicCatalogApi(String baseUrl) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    List<JsonNode> list(String resource, String token) throws IOException, InterruptedException {
        JsonNode response = send("GET", "/" + resource, token, null);
        var result = new ArrayList<JsonNode>();
        response.forEach(result::add);
        return result;
    }

    JsonNode save(String resource, Long id, String token, Map<String, Object> values)
            throws IOException, InterruptedException {
        String path = "/" + resource + (id == null ? "" : "/" + id);
        return send(id == null ? "POST" : "PUT", path, token, values);
    }

    JsonNode changeStatus(String resource, long id, String token, String status)
            throws IOException, InterruptedException {
        return send("PUT", "/" + resource + "/" + id + "/status", token, Map.of("status", status));
    }

    private JsonNode send(String method, String path, String token, Object body)
            throws IOException, InterruptedException {
        URI uri = URI.create(baseUrl + "/api" + path);
        var builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json");
        if (body == null) builder.method(method, HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IOException("Không kết nối được API tại " + uri
                    + ". Hãy kiểm tra server REST và cổng HTTP.", e);
        }
        JsonNode result = response.body().isBlank() ? JSON.nullNode() : JSON.readTree(response.body());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String message = result.path("message").asText("");
            if (message.isBlank()) message = result.path("detail").asText("");
            if (message.isBlank()) message = result.path("error").asText("Không rõ lỗi");
            throw new IOException("API trả HTTP " + response.statusCode() + " (" + message + ") tại " + uri + ".");
        }
        return result;
    }
}
