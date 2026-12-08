package vn.quanlythuctap.api.socket;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

/**
 * Configures strict TLS 1.2/1.3 contexts for both UnifiedSocketServer and UnifiedSocketClient.
 * Never bypasses certificate validation.
 */
public final class TlsContextFactory {
    private static final String[] ENABLED_PROTOCOLS = {"TLSv1.3", "TLSv1.2"};

    private TlsContextFactory() {}

    public static SSLServerSocketFactory createServerSocketFactory(
            Path keystorePath,
            char[] keystorePassword,
            String keyStoreType
    ) throws IOException, GeneralSecurityException {
        if (keystorePath == null || !Files.isRegularFile(keystorePath)) {
            throw new IOException("Không tìm thấy file TLS keystore: " + keystorePath);
        }
        String type = (keyStoreType == null || keyStoreType.isBlank()) ? "PKCS12" : keyStoreType;
        KeyStore ks = KeyStore.getInstance(type);
        try (InputStream in = Files.newInputStream(keystorePath)) {
            ks.load(in, keystorePassword);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, keystorePassword);

        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        return new HardenedServerSocketFactory(ctx.getServerSocketFactory());
    }

    public static SSLSocketFactory createClientSocketFactory(
            Path truststorePath,
            char[] truststorePassword,
            String trustStoreType,
            boolean verifyHostname
    ) throws IOException, GeneralSecurityException {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        if (truststorePath != null) {
            if (!Files.isRegularFile(truststorePath)) {
                throw new IOException("Không tìm thấy file TLS truststore: " + truststorePath);
            }
            String type = (trustStoreType == null || trustStoreType.isBlank()) ? "PKCS12" : trustStoreType;
            KeyStore ts = KeyStore.getInstance(type);
            try (InputStream in = Files.newInputStream(truststorePath)) {
                ts.load(in, truststorePassword);
            }
            tmf.init(ts);
        } else {
            // Use JVM default trusted CA certificates (e.g., Let's Encrypt / system CAs)
            tmf.init((KeyStore) null);
        }
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        return new HardenedClientSocketFactory(ctx.getSocketFactory(), verifyHostname);
    }

    private static final class HardenedServerSocketFactory extends SSLServerSocketFactory {
        private final SSLServerSocketFactory delegate;

        HardenedServerSocketFactory(SSLServerSocketFactory delegate) {
            this.delegate = delegate;
        }

        private ServerSocket configure(ServerSocket s) {
            if (s instanceof SSLServerSocket ssl) {
                ssl.setEnabledProtocols(ENABLED_PROTOCOLS);
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public ServerSocket createServerSocket() throws IOException { return configure(delegate.createServerSocket()); }
        @Override public ServerSocket createServerSocket(int port) throws IOException { return configure(delegate.createServerSocket(port)); }
        @Override public ServerSocket createServerSocket(int port, int backlog) throws IOException { return configure(delegate.createServerSocket(port, backlog)); }
        @Override public ServerSocket createServerSocket(int port, int backlog, InetAddress ifAddress) throws IOException {
            return configure(delegate.createServerSocket(port, backlog, ifAddress));
        }
    }

    private static final class HardenedClientSocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final boolean verifyHostname;

        HardenedClientSocketFactory(SSLSocketFactory delegate, boolean verifyHostname) {
            this.delegate = delegate;
            this.verifyHostname = verifyHostname;
        }

        private Socket configure(Socket s) {
            if (s instanceof SSLSocket ssl) {
                ssl.setEnabledProtocols(ENABLED_PROTOCOLS);
                if (verifyHostname) {
                    SSLParameters params = ssl.getSSLParameters();
                    params.setEndpointIdentificationAlgorithm("HTTPS");
                    ssl.setSSLParameters(params);
                }
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket() throws IOException { return configure(delegate.createSocket()); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return configure(delegate.createSocket(s, host, port, autoClose));
        }
        @Override public Socket createSocket(String host, int port) throws IOException { return configure(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return configure(delegate.createSocket(host, port, localHost, localPort));
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return configure(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return configure(delegate.createSocket(address, port, localAddress, localPort));
        }
    }
}
