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
    private final ClientSessionManager sessionManager;
    private final RequestDispatcher dispatcher;
    private final SocketEventListener events;
    private final int maxConnections;
    private final int readTimeoutMs;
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

    private void acceptLoop() {
        while (!closed) {
            Socket socket = null;
            try {
                socket = listener.accept();
                String remoteIp = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "unknown";
                if (activeSockets.size() >= maxConnections) {
                    events.onSecurityEvent("-", remoteIp, null,
                            "Từ chối kết nối: vượt giới hạn " + maxConnections + " kết nối đồng thời.",
                            ErrorCode.RATE_LIMITED.name());
                    try { socket.close(); } catch (IOException ignored) {}
                    continue;
                }
                socket.setSoTimeout(readTimeoutMs);
                socket.setTcpNoDelay(true);
                activeSockets.add(socket);
                Socket accepted = socket;
                workers.execute(() -> handleClient(accepted));
            } catch (RejectedExecutionException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    try { socket.close(); } catch (IOException ignored) {}
                }
                events.onServerError("-", "-", null, "SocketGateway", ErrorCode.INTERNAL_ERROR.name(),
                        "Hàng đợi worker Socket đã đầy, từ chối kết nối mới.", e);
            } catch (IOException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    try { socket.close(); } catch (IOException ignored) {}
                }
                if (!closed) {
                    events.onServerError("-", "-", null, "SocketGateway", ErrorCode.INTERNAL_ERROR.name(),
                            "Lỗi accept kết nối Socket.", e);
                }
            }
        }
    }

    private void handleClient(Socket socket) {
        String remoteIp = socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : "unknown";
        String clientId = sessionManager.registerConnection(socket);
        events.onClientConnected(clientId, remoteIp);
        boolean kicked = false;

        try (socket) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));

            while (!closed && !socket.isClosed()) {
                Request request;
                try {
                    request = ProtocolEnvelope.readFrame(in, Request.class, maxFrameBytes);
                } catch (SocketTimeoutException timeout) {
                    break; // Idle timeout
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
                ProtocolEnvelope.writeFrame(out, response, maxFrameBytes);
            }
        } catch (IOException e) {
            // Check if kicked or unexpected disconnect
            kicked = sessionManager.listAllClients().stream()
                    .anyMatch(c -> c.clientId().equals(clientId)
                            && c.status() == ClientSessionManager.ConnectionStatus.KICKED);
        } finally {
            activeSockets.remove(socket);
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
