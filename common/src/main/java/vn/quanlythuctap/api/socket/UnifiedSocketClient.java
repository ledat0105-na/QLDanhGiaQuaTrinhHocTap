package vn.quanlythuctap.api.socket;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;

import javax.net.SocketFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Thread-safe persistent TCP/TLS client for the Unified Socket Gateway.
 * Supports bounded reconnect, requestId correlation, and connection state callbacks.
 */
public final class UnifiedSocketClient implements AutoCloseable {
    public enum ConnectionState {
        DISCONNECTED,
        CONNECTING,
        CONNECTED,
        RECONNECTING
    }

    private final String host;
    private final int port;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final boolean reconnectEnabled;
    private final int maxReconnectAttempts;
    private final SocketFactory socketFactory;
    private final int maxFrameBytes;

    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    private volatile ConnectionState state = ConnectionState.DISCONNECTED;
    private volatile Consumer<ConnectionState> stateListener;
    private volatile boolean closed;

    public UnifiedSocketClient(String host, int port) {
        this(host, port, 5000, 15000, true, 2, null, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
    }

    public UnifiedSocketClient(
            String host,
            int port,
            int connectTimeoutMs,
            int readTimeoutMs,
            boolean reconnectEnabled,
            int maxReconnectAttempts,
            SocketFactory socketFactory,
            int maxFrameBytes
    ) {
        this.host = host;
        this.port = port;
        this.connectTimeoutMs = Math.max(500, connectTimeoutMs);
        this.readTimeoutMs = Math.max(1000, readTimeoutMs);
        this.reconnectEnabled = reconnectEnabled;
        this.maxReconnectAttempts = Math.max(0, maxReconnectAttempts);
        this.socketFactory = socketFactory == null ? SocketFactory.getDefault() : socketFactory;
        this.maxFrameBytes = maxFrameBytes > 0 ? maxFrameBytes : ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES;
    }

    public void setStateListener(Consumer<ConnectionState> listener) {
        this.stateListener = listener;
    }

    public ConnectionState state() {
        return state;
    }

    public synchronized void connect() throws IOException {
        if (closed) {
            throw new IOException("Client đã đóng.");
        }
        if (isConnected()) {
            return;
        }
        updateState(ConnectionState.CONNECTING);
        openSocket();
        updateState(ConnectionState.CONNECTED);
    }

    public synchronized Response send(String action, String sessionToken, Object payload)
            throws IOException, BusinessException {
        return sendWithRequestId(UUID.randomUUID().toString(), action, sessionToken, payload);
    }

    public synchronized Response sendWithRequestId(String requestId, String action, String sessionToken, Object payload)
            throws IOException, BusinessException {
        if (closed) {
            throw new IOException("Client đã đóng.");
        }
        Request request = Request.of(requestId, action, sessionToken, payload);
        int attempts = 0;
        while (true) {
            try {
                if (!isConnected()) {
                    updateState(attempts == 0 ? ConnectionState.CONNECTING : ConnectionState.RECONNECTING);
                    openSocket();
                    updateState(ConnectionState.CONNECTED);
                }
                ProtocolEnvelope.writeFrame(out, request, maxFrameBytes);
                Response response = ProtocolEnvelope.readFrame(in, Response.class, maxFrameBytes);
                if (response == null) {
                    throw new IOException("Server đã đóng kết nối.");
                }
                if (!request.requestId().equals(response.requestId())) {
                    throw new IOException("Sai lệch requestId phản hồi từ server.");
                }
                if (!response.success()) {
                    throw new BusinessException(response.message());
                }
                return response;
            } catch (SocketTimeoutException timeout) {
                closeSocketQuietly();
                updateState(ConnectionState.DISCONNECTED);
                throw timeout;
            } catch (IOException ioEx) {
                closeSocketQuietly();
                if (!reconnectEnabled || attempts >= maxReconnectAttempts || closed) {
                    updateState(ConnectionState.DISCONNECTED);
                    throw ioEx;
                }
                attempts++;
                updateState(ConnectionState.RECONNECTING);
                try {
                    Thread.sleep(Math.min(1000L * attempts, 3000L));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    updateState(ConnectionState.DISCONNECTED);
                    throw new IOException("Bị gián đoạn khi kết nối lại.", interrupted);
                }
            }
        }
    }

    public synchronized boolean isConnected() {
        return socket != null && socket.isConnected() && !socket.isClosed();
    }

    private void openSocket() throws IOException {
        closeSocketQuietly();
        Socket s = socketFactory.createSocket();
        try {
            s.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            s.setSoTimeout(readTimeoutMs);
            s.setTcpNoDelay(true);
            this.socket = s;
            this.in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            this.out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
        } catch (IOException e) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
            throw e;
        }
    }

    private void closeSocketQuietly() {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
        socket = null;
        in = null;
        out = null;
    }

    private void updateState(ConnectionState next) {
        this.state = next;
        Consumer<ConnectionState> listener = this.stateListener;
        if (listener != null) {
            try {
                listener.accept(next);
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        closeSocketQuietly();
        updateState(ConnectionState.DISCONNECTED);
    }
}
