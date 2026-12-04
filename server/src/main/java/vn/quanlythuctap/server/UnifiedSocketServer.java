package vn.quanlythuctap.server;

import java.io.*;
import java.net.*;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.quanlythuctap.api.*;

/**
 * Single central standalone TCP Socket Server using java.net.ServerSocket.
 * Handles concurrent clients via a bounded ThreadPoolExecutor and routes every
 * subsystem through SocketDispatcher without HTTP, REST, or RMI.
 */
public final class UnifiedSocketServer implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(UnifiedSocketServer.class);
    private static final int MAX_REQUESTS_PER_CONNECTION = 500;

    private final ServerSocket serverSocket;
    private final ThreadPoolExecutor workers;
    private final Thread acceptor;
    private final SocketDispatcher dispatcher;
    private final int socketTimeoutMs;
    private final Set<Socket> activeSockets = ConcurrentHashMap.newKeySet();
    private final AtomicInteger totalConnections = new AtomicInteger();
    private volatile boolean closed;

    public UnifiedSocketServer(ServerConfig config, SocketDispatcher dispatcher) throws IOException {
        this.dispatcher = dispatcher;
        this.socketTimeoutMs = config.socketTimeoutMs();
        this.serverSocket = new ServerSocket();
        this.serverSocket.setReuseAddress(true);
        InetAddress bindAddress = "0.0.0.0".equals(config.host()) || "*".equals(config.host())
                ? null : InetAddress.getByName(config.host());
        this.serverSocket.bind(new InetSocketAddress(bindAddress, config.port()), 128);
        int maxWorkers = config.maxWorkers();
        this.workers = new ThreadPoolExecutor(
                maxWorkers,
                maxWorkers,
                30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(config.queueCapacity()),
                r -> {
                    Thread t = new Thread(r, "qltt-socket-worker");
                    t.setDaemon(true);
                    return t;
                });
        this.workers.allowCoreThreadTimeOut(true);
        this.acceptor = new Thread(this::acceptLoop, "qltt-socket-acceptor");
        this.acceptor.setDaemon(true);
        this.acceptor.start();
    }

    public int port() { return serverSocket.getLocalPort(); }
    public String host() { return serverSocket.getInetAddress().getHostAddress(); }
    public int activeClients() { return activeSockets.size(); }
    public int totalConnections() { return totalConnections.get(); }
    public boolean isRunning() { return !closed && !serverSocket.isClosed(); }

    private void acceptLoop() {
        while (!closed) {
            Socket socket = null;
            try {
                socket = serverSocket.accept();
                socket.setSoTimeout(socketTimeoutMs);
                socket.setTcpNoDelay(true);
                activeSockets.add(socket);
                totalConnections.incrementAndGet();
                Socket accepted = socket;
                workers.execute(() -> handleClient(accepted));
            } catch (RejectedExecutionException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    closeQuietly(socket);
                }
                LOG.warn("Từ chối kết nối TCP mới vì hàng đợi xử lý đã đầy.");
            } catch (IOException e) {
                if (socket != null) {
                    activeSockets.remove(socket);
                    closeQuietly(socket);
                }
                if (!closed) {
                    LOG.warn("Lỗi nhận kết nối TCP: {}", e.getMessage());
                }
            }
        }
    }

    private void handleClient(Socket socket) {
        String peer = socket.getInetAddress().getHostAddress() + ":" + socket.getPort();
        try (socket) {
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            int handled = 0;
            while (!closed && handled < MAX_REQUESTS_PER_CONNECTION) {
                SocketRequest.Frame frame;
                try {
                    frame = SocketProtocol.readRequest(in);
                } catch (EOFException | SocketTimeoutException e) {
                    break; // Clean end-of-stream or idle close
                } catch (IOException e) {
                    LOG.debug("Gói tin TCP không hợp lệ từ {}: {}", peer, e.getMessage());
                    try {
                        SocketProtocol.writeResponse(out,
                                SocketResponse.error("invalid", 400, "BAD_REQUEST", e.getMessage()), null);
                    } catch (IOException ignored) {}
                    break;
                }
                handled++;
                SocketResponse.Frame reply = dispatcher.dispatch(frame, activeSockets.size());
                SocketProtocol.writeResponse(out, reply.response(), reply.fileBytes());
            }
        } catch (IOException e) {
            if (!closed) {
                LOG.debug("Kết nối TCP từ {} đã đóng: {}", peer, e.getMessage());
            }
        } finally {
            activeSockets.remove(socket);
        }
    }

    private static void closeQuietly(Socket socket) {
        try { socket.close(); } catch (IOException ignored) {}
    }

    @Override
    public void close() throws IOException {
        closed = true;
        try { serverSocket.close(); } catch (IOException ignored) {}
        for (Socket socket : activeSockets) {
            closeQuietly(socket);
        }
        activeSockets.clear();
        workers.shutdownNow();
    }
}
