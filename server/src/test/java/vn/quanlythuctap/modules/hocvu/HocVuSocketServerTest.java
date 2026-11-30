package vn.quanlythuctap.modules.hocvu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class HocVuSocketServerTest {
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void supportsCrudRequestsOverTcpAndReturnsValidationErrors() throws Exception {
        HocVuSocketServer server = new HocVuSocketServer(new HocVuStore(), 0);
        server.start();
        Thread serverThread = new Thread(() -> {
            try {
                server.serve();
            } catch (IOException exception) {
                throw new RuntimeException(exception);
            }
        });
        serverThread.setDaemon(true);
        serverThread.start();

        try (server; HocVuSocketClient client = new HocVuSocketClient("127.0.0.1", server.getLocalPort())) {
            JsonNode unit = client.request("create", "school-units", null,
                objectMapper.readTree("""
                    {"name":"Khoa Công nghệ","type":"KHOA","status":"HOAT_DONG"}
                    """));
            assertEquals(1, unit.path("id").asLong());

            JsonNode list = client.request("list", "school-units", null, null);
            assertEquals(1, list.size());
            assertEquals("Khoa Công nghệ", list.get(0).path("name").asText());

            JsonNode changed = client.request("update", "school-units", 1L,
                objectMapper.readTree("""
                    {"name":"Khoa Kỹ thuật","type":"KHOA","status":"HOAT_DONG"}
                    """));
            assertEquals("Khoa Kỹ thuật", changed.path("name").asText());

            IOException invalid = assertThrows(IOException.class, () -> client.request("create",
                "school-units", null, objectMapper.readTree("""
                    {"name":"","type":"KHOA","status":"HOAT_DONG"}
                    """)));
            assertTrue(invalid.getMessage().contains("Tên đơn vị"));

            client.request("delete", "school-units", 1L, null);
            assertEquals(0, client.request("list", "school-units", null, null).size());

            IOException unknown = assertThrows(IOException.class,
                () -> client.request("list", "unsupported", null, null));
            assertFalse(unknown.getMessage().isBlank());
        }
    }
}
