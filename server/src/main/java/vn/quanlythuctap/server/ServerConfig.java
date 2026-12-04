package vn.quanlythuctap.server;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import vn.quanlythuctap.api.SocketProtocol;

/** Pure Java configuration loader for the central TCP Socket Server (properties + env + CLI). */
public record ServerConfig(
        String mode,
        String host,
        int port,
        String jdbcUrl,
        String jdbcUser,
        String jdbcPassword,
        int maxWorkers,
        int queueCapacity,
        int socketTimeoutMs
) {
    public static ServerConfig load(String[] args) {
        Properties props = loadProperties();
        String mode = resolve("INTERNSHIP_MODE", props.getProperty("internship.mode", "demo"));
        String host = args != null && args.length > 0 && !args[0].isBlank()
                ? args[0].trim()
                : resolve("SOCKET_HOST", props.getProperty("socket.host", "127.0.0.1"));
        String portRaw = args != null && args.length > 1 && !args[1].isBlank()
                ? args[1].trim()
                : resolve("SOCKET_PORT", props.getProperty("socket.port", Integer.toString(SocketProtocol.DEFAULT_PORT)));
        int port = parseInt(portRaw, "Cổng TCP Socket phải là số nguyên từ 1 đến 65535.", 1, 65535);
        String jdbcUrl = resolve("DB_URL", props.getProperty("internship.jdbc-url",
                "jdbc:mysql://127.0.0.1:3306/quan_ly_thuc_tap?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Ho_Chi_Minh&connectTimeout=5000&socketTimeout=25000"));
        String jdbcUser = resolve("DB_USER", props.getProperty("internship.jdbc-user", "thuctap_app"));
        String jdbcPassword = resolveAllowEmpty("DB_PASSWORD", props.getProperty("internship.jdbc-password", ""));
        int maxWorkers = parseInt(resolve("SOCKET_MAX_WORKERS", props.getProperty("socket.max-workers", "32")),
                "SOCKET_MAX_WORKERS không hợp lệ.", 4, 256);
        int queueCapacity = parseInt(resolve("SOCKET_QUEUE_CAPACITY", props.getProperty("socket.queue-capacity", "128")),
                "SOCKET_QUEUE_CAPACITY không hợp lệ.", 8, 2048);
        int socketTimeoutMs = parseInt(resolve("SOCKET_TIMEOUT_MS", props.getProperty("socket.timeout-ms", "30000")),
                "SOCKET_TIMEOUT_MS không hợp lệ.", 1000, 300_000);
        return new ServerConfig(mode, host, port, jdbcUrl, jdbcUser, jdbcPassword, maxWorkers, queueCapacity, socketTimeoutMs);
    }

    public static ServerConfig demo(int port) {
        return new ServerConfig("demo", "127.0.0.1", port, "", "", "", 32, 128, 30_000);
    }

    public static ServerConfig mysql(int port, String jdbcUrl, String jdbcUser, String jdbcPassword) {
        return new ServerConfig("mysql", "127.0.0.1", port, jdbcUrl, jdbcUser, jdbcPassword, 32, 128, 30_000);
    }

    private static Properties loadProperties() {
        Properties props = new Properties();
        try (InputStream in = ServerConfig.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) props.load(in);
        } catch (IOException ignored) {
            // Fall back to defaults and environment variables.
        }
        return props;
    }

    private static String resolve(String envName, String fallback) {
        String env = System.getenv(envName);
        if (env != null && !env.isBlank()) return env.trim();
        String sys = System.getProperty(envName);
        if (sys != null && !sys.isBlank()) return sys.trim();
        return fallback == null ? "" : expandPlaceholder(fallback.trim());
    }

    private static String resolveAllowEmpty(String envName, String fallback) {
        String env = System.getenv(envName);
        if (env != null) return env;
        String sys = System.getProperty(envName);
        if (sys != null) return sys;
        return fallback == null ? "" : expandPlaceholder(fallback);
    }

    private static String expandPlaceholder(String value) {
        if (value.startsWith("${") && value.endsWith("}")) {
            String inner = value.substring(2, value.length() - 1);
            int colon = inner.indexOf(':');
            String key = colon >= 0 ? inner.substring(0, colon) : inner;
            String def = colon >= 0 ? inner.substring(colon + 1) : "";
            String env = System.getenv(key);
            if (env != null) return env;
            String sys = System.getProperty(key);
            if (sys != null) return sys;
            return def;
        }
        return value;
    }

    private static int parseInt(String raw, String message, int min, int max) {
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < min || val > max) throw new IllegalArgumentException(message);
            return val;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(message, e);
        }
    }
}
