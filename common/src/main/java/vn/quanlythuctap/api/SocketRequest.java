package vn.quanlythuctap.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;

/** Unified request envelope sent over the central TCP Socket protocol. */
public record SocketRequest(
        String requestId,
        String action,
        String token,
        Map<String, String> params,
        JsonNode payload,
        String fileName,
        String contentType
) {
    public record Frame(SocketRequest request, byte[] fileBytes) {
        public byte[] safeFileBytes() {
            return fileBytes == null ? new byte[0] : fileBytes;
        }
    }
}
