package vn.quanlythuctap.api;

import com.fasterxml.jackson.databind.JsonNode;

/** Unified response envelope returned by the central TCP Socket server. */
public record SocketResponse(
        String requestId,
        boolean ok,
        int code,
        String status,
        String message,
        JsonNode data,
        String fileName,
        String contentType
) {
    public record Frame(SocketResponse response, byte[] fileBytes) {
        public byte[] safeFileBytes() {
            return fileBytes == null ? new byte[0] : fileBytes;
        }
    }

    public static SocketResponse ok(String requestId, String message, JsonNode data) {
        return new SocketResponse(requestId, true, 200, "OK",
                message == null ? "OK" : message, data, null, null);
    }

    public static SocketResponse file(String requestId, String fileName, String contentType) {
        return new SocketResponse(requestId, true, 200, "OK", "OK", null, fileName, contentType);
    }

    public static SocketResponse error(String requestId, int code, String status, String message) {
        return new SocketResponse(requestId, false, code, status == null ? "ERROR" : status,
                message == null || message.isBlank() ? "Yêu cầu không hợp lệ." : message,
                null, null, null);
    }
}
