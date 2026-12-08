package vn.quanlythuctap.server.socket;

import vn.quanlythuctap.api.InternshipRemote.Session;

import java.io.IOException;
import java.net.Socket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Tracks live TCP client connections, authenticated user bindings, recent activity,
 * and supports administrative disconnection. Distinguishes network connections from
 * authenticated sessions.
 */
public final class ClientSessionManager {
    public enum ConnectionStatus {
        ONLINE,
        OFFLINE,
        KICKED
    }

    public record ClientSnapshot(
            String clientId,
            String remoteIp,
            int remotePort,
            Instant connectedAt,
            Instant lastActivityAt,
            boolean authenticated,
            long accountId,
            String username,
            String displayName,
            String role,
            String lastAction,
            String lastRequestId,
            long lastLatencyMs,
            ConnectionStatus status
    ) {}

    public record ActivityEntry(
            Instant timestamp,
            String clientId,
            String username,
            String remoteIp,
            String action,
            String requestId,
            long latencyMs,
            boolean success,
            String detail
    ) {}

    private static final class ClientRecord {
        final String clientId;
        final Socket socket;
        final String remoteIp;
        final int remotePort;
        final Instant connectedAt;
        volatile Instant lastActivityAt;
        volatile boolean authenticated;
        volatile long accountId;
        volatile String username;
        volatile String displayName;
        volatile String role;
        volatile String sessionToken;
        volatile String lastAction = "-";
        volatile String lastRequestId = "-";
        volatile long lastLatencyMs;
        volatile ConnectionStatus status = ConnectionStatus.ONLINE;

        ClientRecord(String clientId, Socket socket, String remoteIp, int remotePort, Instant connectedAt) {
            this.clientId = clientId;
            this.socket = socket;
            this.remoteIp = remoteIp;
            this.remotePort = remotePort;
            this.connectedAt = connectedAt;
            this.lastActivityAt = connectedAt;
        }

        ClientSnapshot snapshot() {
            return new ClientSnapshot(
                    clientId, remoteIp, remotePort, connectedAt, lastActivityAt,
                    authenticated, accountId, username, displayName, role,
                    lastAction, lastRequestId, lastLatencyMs, status
            );
        }
    }

    private static final int MAX_RECENT_OFFLINE = 200;
    private static final int MAX_ACTIVITY_HISTORY = 500;

    private final Map<String, ClientRecord> liveClients = new ConcurrentHashMap<>();
    private final Deque<ClientSnapshot> recentOffline = new ConcurrentLinkedDeque<>();
    private final Deque<ActivityEntry> activityHistory = new ConcurrentLinkedDeque<>();

    public String registerConnection(Socket socket) {
        String clientId = "cli-" + UUID.randomUUID().toString().substring(0, 8);
        String ip = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "unknown";
        int port = socket.getPort();
        liveClients.put(clientId, new ClientRecord(clientId, socket, ip, port, Instant.now()));
        return clientId;
    }

    public void bindAuthenticatedUser(String clientId, String username, Session session) {
        ClientRecord rec = liveClients.get(clientId);
        if (rec == null || session == null) return;
        rec.authenticated = true;
        rec.accountId = session.accountId();
        rec.username = username;
        rec.displayName = session.name();
        rec.role = session.role();
        rec.sessionToken = session.token();
        rec.lastActivityAt = Instant.now();
    }

    public void clearAuthentication(String clientId) {
        ClientRecord rec = liveClients.get(clientId);
        if (rec == null) return;
        rec.authenticated = false;
        rec.accountId = 0;
        rec.username = null;
        rec.displayName = null;
        rec.role = null;
        rec.sessionToken = null;
        rec.lastActivityAt = Instant.now();
    }

    public void recordRequest(String clientId, String action, String requestId, long latencyMs, boolean success, String detail) {
        ClientRecord rec = liveClients.get(clientId);
        Instant now = Instant.now();
        String user = null;
        String ip = "unknown";
        if (rec != null) {
            rec.lastActivityAt = now;
            rec.lastAction = action;
            rec.lastRequestId = requestId;
            rec.lastLatencyMs = latencyMs;
            user = rec.username;
            ip = rec.remoteIp;
        }
        activityHistory.addFirst(new ActivityEntry(now, clientId, user, ip, action, requestId, latencyMs, success, detail));
        while (activityHistory.size() > MAX_ACTIVITY_HISTORY) {
            activityHistory.pollLast();
        }
    }

    public void markDisconnected(String clientId, boolean kicked) {
        ClientRecord rec = liveClients.remove(clientId);
        if (rec == null) return;
        rec.status = kicked ? ConnectionStatus.KICKED : ConnectionStatus.OFFLINE;
        rec.lastActivityAt = Instant.now();
        recentOffline.addFirst(rec.snapshot());
        while (recentOffline.size() > MAX_RECENT_OFFLINE) {
            recentOffline.pollLast();
        }
    }

    public boolean kickClient(String clientId) {
        ClientRecord rec = liveClients.get(clientId);
        if (rec == null) return false;
        rec.status = ConnectionStatus.KICKED;
        try {
            rec.socket.close();
        } catch (IOException ignored) {
        }
        return true;
    }

    public int onlineCount() {
        return liveClients.size();
    }

    public List<ClientSnapshot> listAllClients() {
        List<ClientSnapshot> result = new ArrayList<>(liveClients.size() + recentOffline.size());
        for (ClientRecord rec : liveClients.values()) {
            result.add(rec.snapshot());
        }
        result.addAll(recentOffline);
        return Collections.unmodifiableList(result);
    }

    public List<ActivityEntry> listActivityHistory() {
        return List.copyOf(activityHistory);
    }
}
