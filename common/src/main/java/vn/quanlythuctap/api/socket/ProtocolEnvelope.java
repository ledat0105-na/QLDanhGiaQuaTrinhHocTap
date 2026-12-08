package vn.quanlythuctap.api.socket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Versioned JSON envelope and length-prefixed framing for the Unified TCP/TLS Socket Gateway.
 * Replaces Java native ObjectOutputStream/ObjectInputStream serialization.
 */
public final class ProtocolEnvelope {
    public static final String PROTOCOL_VERSION = "1.0";
    public static final int DEFAULT_MAX_FRAME_BYTES = 4 * 1024 * 1024; // 4 MB

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

    private ProtocolEnvelope() {}

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    public enum ErrorCode {
        OK,
        INVALID_REQUEST,
        UNSUPPORTED_VERSION,
        UNSUPPORTED_ACTION,
        UNAUTHORIZED,
        FORBIDDEN,
        VALIDATION_ERROR,
        CONFLICT,
        RATE_LIMITED,
        TIMEOUT,
        PAYLOAD_TOO_LARGE,
        DATABASE_ERROR,
        INTERNAL_ERROR
    }

    public record Request(
            String requestId,
            String protocolVersion,
            String action,
            String sessionToken,
            JsonNode payload
    ) {
        public static Request of(String action, String sessionToken, Object payloadObj) {
            JsonNode node = payloadObj == null ? MAPPER.createObjectNode() : MAPPER.valueToTree(payloadObj);
            return new Request(UUID.randomUUID().toString(), PROTOCOL_VERSION, action, sessionToken, node);
        }

        public static Request of(String requestId, String action, String sessionToken, Object payloadObj) {
            JsonNode node = payloadObj == null ? MAPPER.createObjectNode() : MAPPER.valueToTree(payloadObj);
            String id = (requestId == null || requestId.isBlank()) ? UUID.randomUUID().toString() : requestId;
            return new Request(id, PROTOCOL_VERSION, action, sessionToken, node);
        }
    }

    public record Response(
            String requestId,
            boolean success,
            String errorCode,
            String message,
            JsonNode payload
    ) {
        public static Response ok(String requestId, Object payloadObj) {
            JsonNode node = payloadObj == null ? MAPPER.createObjectNode() : MAPPER.valueToTree(payloadObj);
            return new Response(requestId, true, ErrorCode.OK.name(), "OK", node);
        }

        public static Response error(String requestId, ErrorCode code, String message) {
            return new Response(
                    requestId,
                    false,
                    code == null ? ErrorCode.INTERNAL_ERROR.name() : code.name(),
                    message == null ? "Lỗi xử lý yêu cầu." : message,
                    MAPPER.createObjectNode()
            );
        }
    }

    public static void writeFrame(DataOutputStream out, Object message, int maxBytes) throws IOException {
        byte[] bytes = MAPPER.writeValueAsBytes(message);
        if (bytes.length > maxBytes) {
            throw new IOException("Kích thước gói tin vượt giới hạn (" + bytes.length + " > " + maxBytes + " bytes).");
        }
        out.writeInt(bytes.length);
        out.write(bytes);
        out.flush();
    }

    public static <T> T readFrame(DataInputStream in, Class<T> type, int maxBytes) throws IOException {
        int length;
        try {
            length = in.readInt();
        } catch (EOFException e) {
            return null; // Clean client disconnect between frames
        }
        if (length <= 0 || length > maxBytes) {
            throw new IOException("Độ dài gói tin không hợp lệ: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        try {
            return MAPPER.readValue(bytes, type);
        } catch (IOException e) {
            throw new IOException("Gói tin JSON không hợp lệ: " + e.getMessage(), e);
        }
    }
}
