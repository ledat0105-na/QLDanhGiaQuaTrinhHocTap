package vn.quanlythuctap.server.socket;

/** Protocol-level error mapped cleanly to SocketResponse status codes (no HTTP/Servlet types). */
public final class SocketFailure extends RuntimeException {
    private final int code;
    private final String status;

    public SocketFailure(int code, String status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public int code() { return code; }
    public String status() { return status; }

    public static SocketFailure badRequest(String message) {
        return new SocketFailure(400, "BAD_REQUEST", message);
    }

    public static SocketFailure unauthorized(String message) {
        return new SocketFailure(401, "UNAUTHORIZED", message);
    }

    public static SocketFailure forbidden(String message) {
        return new SocketFailure(403, "FORBIDDEN", message);
    }

    public static SocketFailure notFound(String message) {
        return new SocketFailure(404, "NOT_FOUND", message);
    }

    public static SocketFailure conflict(String message) {
        return new SocketFailure(409, "CONFLICT", message);
    }

    public static SocketFailure payloadTooLarge(String message) {
        return new SocketFailure(413, "PAYLOAD_TOO_LARGE", message);
    }

    public static SocketFailure serviceUnavailable(String message) {
        return new SocketFailure(503, "SERVICE_UNAVAILABLE", message);
    }
}
