package vn.quanlythuctap.server.socket;

import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.TlsContextFactory;

import javax.net.SocketFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Path;

/**
 * Lightweight socket-only healthcheck probe for Docker / systemd.
 * Sends a length-prefixed {@code PING} envelope to {@link UnifiedSocketServer} (TLS or TCP)
 * and exits 0 only when {@code success == true && payload.pong == true}.
 */
public final class SocketHealthCheck {
    private SocketHealthCheck() {}

    public static boolean ping(String host, int port, SocketFactory socketFactory, int timeoutMs) {
        try (Socket socket = socketFactory.createSocket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            socket.setSoTimeout(timeoutMs);
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            ProtocolEnvelope.writeFrame(out, Request.of("PING", "", null), ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
            Response resp = ProtocolEnvelope.readFrame(in, Response.class, ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES);
            return resp != null && resp.success() && resp.payload() != null && resp.payload().path("pong").asBoolean(false);
        } catch (Exception e) {
            return false;
        }
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : env("HEALTHCHECK_HOST", "127.0.0.1");
        int port = Integer.parseInt(args.length > 1 ? args[1] : env("SERVER_PORT", "9443"));
        boolean tls = Boolean.parseBoolean(env("TLS_ENABLED", "false"));
        String trustPath = env("TLS_TRUSTSTORE", env("TLS_KEYSTORE", ""));
        String trustPass = env("TLS_TRUSTSTORE_PASSWORD", env("TLS_KEYSTORE_PASSWORD", ""));
        String trustType = env("TLS_TRUSTSTORE_TYPE", env("TLS_KEYSTORE_TYPE", "PKCS12"));

        SocketFactory factory = SocketFactory.getDefault();
        try {
            if (tls && !trustPath.isBlank()) {
                factory = TlsContextFactory.createClientSocketFactory(Path.of(trustPath), trustPass.toCharArray(), trustType, false);
            }
        } catch (Exception e) {
            System.err.println("HEALTHCHECK TLS init error: " + e.getMessage());
            System.exit(1);
            return;
        }

        boolean ok = ping(host, port, factory, 3000);
        if (!ok) {
            System.err.println("HEALTHCHECK FAILED on " + host + ":" + port);
            System.exit(1);
        }
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return (v == null || v.isBlank()) ? fallback : v.trim();
    }
}
