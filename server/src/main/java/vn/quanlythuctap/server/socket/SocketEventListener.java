package vn.quanlythuctap.server.socket;

/**
 * Callback hook for socket lifecycle, request execution, security, and error events.
 * Implemented by the MonitoringEngine in Phase 5.
 */
public interface SocketEventListener {
    SocketEventListener NOOP = new SocketEventListener() {};

    default void onClientConnected(String clientId, String remoteIp) {}

    default void onClientDisconnected(String clientId, String remoteIp, String username, boolean kicked) {}

    default void onUserAuthenticated(String clientId, String remoteIp, long accountId, String username, String role) {}

    default void onUserLogout(String clientId, String remoteIp, long accountId, String username) {}

    default void onRequestReceived(String clientId, String requestId, String action, String remoteIp) {}

    default void onRequestCompleted(
            String clientId,
            String requestId,
            String action,
            long accountId,
            String username,
            long durationMs,
            boolean success,
            String errorCode
    ) {}

    default void onSecurityEvent(String clientId, String remoteIp, String username, String detail, String errorCode) {}

    default void onServerError(
            String clientId,
            String requestId,
            String username,
            String module,
            String errorCode,
            String safeMessage,
            Throwable error
    ) {}
}
