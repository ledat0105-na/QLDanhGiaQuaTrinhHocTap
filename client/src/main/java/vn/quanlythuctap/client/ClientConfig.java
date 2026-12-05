package vn.quanlythuctap.client;

import vn.quanlythuctap.api.socket.TlsContextFactory;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.net.SocketFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Locale;
import java.util.Properties;

/**
 * Externalized client configuration supporting DEVELOPMENT, TEST, and PRODUCTION environments.
 * Never hardcodes localhost in production; reads from external properties file or env/system properties.
 */
public record ClientConfig(
        Environment environment,
        String serverHost,
        int serverPort,
        boolean tlsEnabled,
        Path tlsTruststore,
        String tlsTruststorePassword,
        String tlsTruststoreType,
        boolean tlsVerifyHostname,
        int connectTimeoutMs,
        int readTimeoutMs,
        boolean reconnectEnabled,
        int maxReconnectAttempts,
        String apiUrl
) {
    public enum Environment {
        DEVELOPMENT,
        TEST,
        PRODUCTION;

        public static Environment parse(String raw) {
            if (raw == null || raw.isBlank()) return DEVELOPMENT;
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "PROD", "PRODUCTION" -> PRODUCTION;
                case "TEST", "STAGING" -> TEST;
                default -> DEVELOPMENT;
            };
        }
    }

    public static ClientConfig load(String[] args) throws IOException {
        Environment env = Environment.parse(firstNonBlank(
                System.getProperty("app.env"),
                System.getenv("APP_ENV"),
                "DEVELOPMENT"
        ));

        Properties props = new Properties();
        Path explicitPath = resolveConfigPath(env);
        if (explicitPath != null && Files.isRegularFile(explicitPath)) {
            try (InputStream in = Files.newInputStream(explicitPath)) {
                props.load(in);
            }
        }

        if (props.containsKey("app.env")) {
            env = Environment.parse(props.getProperty("app.env"));
        }

        String defaultHost = env == Environment.PRODUCTION ? "" : "127.0.0.1";
        String host = firstNonBlank(
                args != null && args.length > 0 ? args[0] : null,
                System.getProperty("server.host"),
                System.getenv("SERVER_HOST"),
                props.getProperty("server.host"),
                defaultHost
        );

        String portStr = firstNonBlank(
                args != null && args.length > 1 ? args[1] : null,
                System.getProperty("server.port"),
                System.getenv("SERVER_PORT"),
                props.getProperty("server.port"),
                "9443"
        );
        int port = Integer.parseInt(portStr);

        boolean tlsDefault = env == Environment.PRODUCTION;
        boolean tlsEnabled = Boolean.parseBoolean(firstNonBlank(
                System.getProperty("tls.enabled"),
                System.getenv("TLS_ENABLED"),
                props.getProperty("tls.enabled"),
                String.valueOf(tlsDefault)
        ));

        String tsPathRaw = firstNonBlank(
                System.getProperty("tls.truststore"),
                System.getenv("TLS_TRUSTSTORE"),
                props.getProperty("tls.truststore"),
                ""
        );
        Path truststore = tsPathRaw.isBlank() ? null : Path.of(tsPathRaw);
        String tsPass = firstNonBlank(
                System.getProperty("tls.truststore.password"),
                System.getenv("TLS_TRUSTSTORE_PASSWORD"),
                props.getProperty("tls.truststore.password"),
                ""
        );
        String tsType = firstNonBlank(
                props.getProperty("tls.truststore.type"),
                "PKCS12"
        );
        boolean verifyHostname = Boolean.parseBoolean(firstNonBlank(
                props.getProperty("tls.verify.hostname"),
                String.valueOf(env == Environment.PRODUCTION)
        ));

        int connectTimeout = Integer.parseInt(firstNonBlank(
                props.getProperty("connection.timeout"), "5000"));
        int readTimeout = Integer.parseInt(firstNonBlank(
                props.getProperty("read.timeout"), "15000"));
        boolean reconnectEnabled = Boolean.parseBoolean(firstNonBlank(
                props.getProperty("reconnect.enabled"), "true"));
        int maxReconnect = Integer.parseInt(firstNonBlank(
                props.getProperty("reconnect.max_attempts"), "3"));

        if (env == Environment.PRODUCTION && host.isBlank()) {
            throw new IllegalStateException("Môi trường PRODUCTION yêu cầu cấu hình server.host (địa chỉ VPS) trong file config hoặc biến môi trường SERVER_HOST.");
        }

        String apiUrl = firstNonBlank(
                args != null && args.length > 2 ? args[2] : null,
                System.getProperty("internship.api-url"),
                props.getProperty("api.url"),
                (tlsEnabled ? "https://" : "http://") + (host.isBlank() ? "127.0.0.1" : host) + ":8080"
        );

        return new ClientConfig(
                env, host, port, tlsEnabled, truststore, tsPass, tsType, verifyHostname,
                connectTimeout, readTimeout, reconnectEnabled, maxReconnect, apiUrl
        );
    }

    public UnifiedSocketClient createSocketClient() throws IOException, GeneralSecurityException {
        SocketFactory sf = null;
        if (tlsEnabled) {
            sf = TlsContextFactory.createClientSocketFactory(
                    tlsTruststore,
                    tlsTruststorePassword == null ? new char[0] : tlsTruststorePassword.toCharArray(),
                    tlsTruststoreType,
                    tlsVerifyHostname
            );
        }
        return new UnifiedSocketClient(
                serverHost,
                serverPort,
                connectTimeoutMs,
                readTimeoutMs,
                reconnectEnabled,
                maxReconnectAttempts,
                sf,
                4 * 1024 * 1024
        );
    }

    private static Path resolveConfigPath(Environment env) {
        String explicit = firstNonBlank(
                System.getProperty("client.config"),
                System.getenv("CLIENT_CONFIG"),
                ""
        );
        if (!explicit.isBlank()) {
            return Path.of(explicit);
        }
        Path envFile = Path.of("config", "client." + env.name().toLowerCase(Locale.ROOT) + ".properties");
        if (Files.isRegularFile(envFile)) return envFile;
        Path fallback = Path.of("config", "client.properties");
        return Files.isRegularFile(fallback) ? fallback : null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return "";
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }
}
