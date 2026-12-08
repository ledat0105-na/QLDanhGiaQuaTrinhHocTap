package vn.quanlythuctap.server.socket;

import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;

import javax.net.ServerSocketFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unified TCP/TLS Socket Gateway.
 * Supports multiple concurrent persistent clients, bounded worker pool, connection limits,
 * framed JSON protocol v1, and monitoring hooks.
 */
public final class UnifiedSocketServer implements AutoCloseable {
    private final ServerSocket listener;
    private final Thread acceptor;
    private final ThreadPoolExecutor workers;
    private final Set<Socket> activeSockets = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, AtomicInteger> activePerIp = new ConcurrentHashMap<>();
    private final ClientSessionManager sessionManager;
    private final RequestDispatcher dispatcher;
    private final SocketEventListener events;
    private final int maxConnections;
    private final int readTimeoutMs;
    private volatile int preAuthReadTimeoutMs = parseIntEnv("SOCKET_PRE_AUTH_TIMEOUT_MS", 10_000, 200);
    private volatile int maxConnectionsPerIp = parseIntEnv("SOCKET_MAX_CONNECTIONS_PER_IP", 120, 1);
    private volatile Set<String> trustedProxies = parseTrustedProxiesEnv();
    private final int maxFrameBytes;
    private volatile boolean closed;

    public UnifiedSocketServer(
            String host,
            int port,
            ClientSessionManager sessionManager,
            RequestDispatcher dispatcher,
            SocketEventListener events
    ) throws IOException {
        this(host, port, 200, 60_000, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES,
                ServerSocketFactory.getDefault(), sessionManager, dispatcher, events);
    }

    public UnifiedSocketServer(
            String host,
            int port,
            int maxConnections,
            int readTimeoutMs,
            int maxFrameBytes,
            ServerSocketFactory serverSocketFactory,
            ClientSessionManager sessionManager,
            RequestDispatcher dispatcher,
            SocketEventListener events
    ) throws IOException {
        this.maxConnections = Math.max(1, maxConnections);
        this.readTimeoutMs = Math.max(2000, readTimeoutMs);
        this.maxFrameBytes = maxFrameBytes > 0 ? maxFrameBytes : ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES;
        this.sessionManager = sessionManager;
        this.dispatcher = dispatcher;
        this.events = events == null ? SocketEventListener.NOOP : events;

        ServerSocketFactory factory = serverSocketFactory == null ? ServerSocketFactory.getDefault() : serverSocketFactory;
        this.listener = factory.createServerSocket();
        this.listener.bind(new InetSocketAddress(host, port), 64);

        this.workers = new ThreadPoolExecutor(
                Math.min(32, this.maxConnections), this.maxConnections, 60L, TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                r -> {
                    Thread t = new Thread(r, "unified-socket-worker");
                    t.setDaemon(true);
                    return t;
                }
        );
        this.workers.allowCoreThreadTimeOut(true);
        this.acceptor = new Thread(this::acceptLoop, "unified-socket-acceptor");
        this.acceptor.setDaemon(true);
        this.acceptor.start();
    }

    public int port() {
        return listener.getLocalPort();
    }

    public ClientSessionManager sessionManager() {
        return sessionManager;
    }

    public UnifiedSocketServer withPreAuthTimeoutMs(int timeoutMs) {
        this.preAuthReadTimeoutMs = Math.max(200, timeoutMs);
        return this;
    }

    public UnifiedSocketServer withMaxConnectionsPerIp(int limit) {
        this.maxConnectionsPerIp = Math.max(1, limit);
        return this;
    }

    public UnifiedSocketServer withTrustedProxies(Set<String> proxies) {
        this.trustedProxies = proxies == null ? Set.of() : Set.copyOf(proxies);
        return this;
    }

    private static Set<String> parseTrustedProxiesEnv() {
        String raw = System.getProperty("trusted.proxies", System.getenv("TRUSTED_PROXIES"));
        if (raw == null || raw.isBlank()) return Set.of();
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public int activeConnectionCount() {
        return activeSockets.size();
    }

    public int activeWorkerCount() {
        return workers.getActiveCount();
    }

    private static int parseIntEnv(String key, int fallback, int min) {
        String raw = System.getProperty(key, System.getenv(key));
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Math.max(min, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void rejectAndClose(Socket socket, String remoteIp, String reason) {
        events.onSecurityEvent("-", remoteIp, null, reason, ErrorCode.RATE_LIMITED.name());
        try {
            socket.setSoTimeout(300);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            ProtocolEnvelope.writeFrame(out, Response.error("-", ErrorCode.RATE_LIMITED, reason), maxFrameBytes);
        } catch (IOException ignored) {
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private boolean tryAcquireIpSlot(String remoteIp) {
        AtomicInteger counter = activePerIp.computeIfAbsent(remoteIp, k -> new AtomicInteger(0));
        while (true) {
            int cur = counter.get();
            if (cur >= maxConnectionsPerIp) return false;
            if (counter.compareAndSet(cur, cur + 1)) return true;
        }
    }

    private void releaseIpSlot(String remoteIp) {
        AtomicInteger counter = activePerIp.get(remoteIp);
        if (counter != null && counter.decrementAndGet() <= 0) {
            activePerIp.remove(remoteIp, counter);
        }
    }

    private void acceptLoop() {
        while (!closed) {
            Socket socket = null;
            String remoteIp = "unknown";
            boolean acquiredIp = false;
            try {
                socket = listener.accept();
                remoteIp = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "unknown";
                if (activeSockets.size() >= maxConnections) {
                    rejectAndClose(socket, remoteIp,
                            "Từ chối kết nối: vượt giới hạn " + maxConnections + " kết nối đồng thời.");
                    continue;
                }
                boolean isTrustedProxy = trustedProxies.contains(remoteIp);
                if (!isTrustedProxy && !tryAcquireIpSlot(remoteIp)) {
                    rejectAndClose(socket, remoteIp,
                            "Từ chối kết nối: vượt giới hạn " + maxConnectionsPerIp + " kết nối đồng thời từ cùng một IP.");
                    continue;
                }
                acquiredIp = !isTrustedProxy;
                socket.setSoTimeout(preAuthReadTimeoutMs);
                socket.setTcpNoDelay(true);
                activeSockets.add(socket);
                Socket accepted = socket;
                String peerIp = remoteIp;
                boolean releaseIpOnExit = acquiredIp;
                workers.execute(() -> handleClient(accepted, peerIp, releaseIpOnExit));
            } catch (RejectedExecutionException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    if (acquiredIp) releaseIpSlot(remoteIp);
                    rejectAndClose(socket, remoteIp, "Hệ thống đang bận, vượt số luồng xử lý đồng thời.");
                }
                events.onServerError("-", "-", null, "SocketGateway", ErrorCode.INTERNAL_ERROR.name(),
                        "Hàng đợi worker Socket đã đầy, từ chối kết nối mới.", e);
            } catch (IOException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    if (acquiredIp) releaseIpSlot(remoteIp);
                    try { socket.close(); } catch (IOException ignored) {}
                }
                if (!closed) {
                    events.onServerError("-", "-", null, "SocketGateway", ErrorCode.INTERNAL_ERROR.name(),
                            "Lỗi accept kết nối Socket.", e);
                }
            }
        }
    }

    private void handleClient(Socket socket, String remoteIp, boolean releaseIpOnExit) {
        String clientId = sessionManager.registerConnection(socket);
        events.onClientConnected(clientId, remoteIp);
        boolean kicked = false;
        boolean authenticated = false;

        try (socket) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            while (!closed && !socket.isClosed()) {
                Request request;
                try {
                    request = ProtocolEnvelope.readFrame(in, Request.class, maxFrameBytes);
                } catch (SocketTimeoutException timeout) {
                    break; // Pre-auth or idle timeout
                } catch (IOException framingError) {
                    events.onSecurityEvent(clientId, remoteIp, null,
                            "Gói tin không hợp lệ: " + framingError.getMessage(),
                            ErrorCode.INVALID_REQUEST.name());
                    try {
                        ProtocolEnvelope.writeFrame(out,
                                Response.error("-", ErrorCode.INVALID_REQUEST, "Gói tin không hợp lệ hoặc vượt kích thước."),
                                maxFrameBytes);
                    } catch (IOException ignored) {}
                    break;
                }

                if (request == null) {
                    break; // Clean EOF
                }

                Response response = dispatcher.dispatch(clientId, remoteIp, request);
                if (!authenticated && response.success()
                        && ("LOGIN".equals(request.action())
                        || (request.sessionToken() != null && !request.sessionToken().isBlank()))) {
                    authenticated = true;
                    socket.setSoTimeout(readTimeoutMs);
                }
                ProtocolEnvelope.writeFrame(out, response, maxFrameBytes);
            }
        } catch (IOException e) {
            // Check if kicked or unexpected disconnect
            kicked = sessionManager.listAllClients().stream()
                    .anyMatch(c -> c.clientId().equals(clientId)
                            && c.status() == ClientSessionManager.ConnectionStatus.KICKED);
        } finally {
            activeSockets.remove(socket);
            if (releaseIpOnExit) releaseIpSlot(remoteIp);
            var snapshotBefore = sessionManager.listAllClients().stream()
                    .filter(c -> c.clientId().equals(clientId))
                    .findFirst()
                    .orElse(null);
            String username = snapshotBefore != null ? snapshotBefore.username() : null;
            if (!kicked && snapshotBefore != null
                    && snapshotBefore.status() == ClientSessionManager.ConnectionStatus.KICKED) {
                kicked = true;
            }
            sessionManager.markDisconnected(clientId, kicked);
            events.onClientDisconnected(clientId, remoteIp, username, kicked);
        }
    }

    @Override
    public void close() throws IOException {
        closed = true;
        listener.close();
        for (Socket s : activeSockets) {
            try { s.close(); } catch (IOException ignored) {}
        }
        workers.shutdownNow();
    }
}
