package vn.quanlythuctap.server.monitoring;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Managed HikariCP pool registry keyed by JDBC URL + user.
 * Pool size is bounded safely below MySQL 8 default max_connections (151),
 * with explicit connectionTimeout, maxLifetime, idleTimeout, and leakDetectionThreshold.
 */
final class DbConnectionPool {
    private static final ConcurrentHashMap<String, HikariDataSource> POOLS = new ConcurrentHashMap<>();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(DbConnectionPool::closeAll, "hikari-pool-shutdown"));
    }

    private DbConnectionPool() {}

    static Connection getConnection(String url, String user, String password, int maxPoolSize, long timeoutMs)
            throws SQLException {
        String key = (url == null ? "" : url) + "|" + (user == null ? "" : user);
        HikariDataSource ds = POOLS.computeIfAbsent(key, k -> createDataSource(url, user, password, maxPoolSize, timeoutMs));
        if (ds.isClosed()) {
            ds = createDataSource(url, user, password, maxPoolSize, timeoutMs);
            POOLS.put(key, ds);
        }
        return ds.getConnection();
    }

    private static HikariDataSource createDataSource(String url, String user, String password, int maxPoolSize, long timeoutMs) {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(url);
        cfg.setUsername(user);
        cfg.setPassword(password);
        // Keep pool safely below MySQL 8 default max_connections=151 with generous headroom
        int boundedMax = Math.max(4, Math.min(maxPoolSize, 40));
        cfg.setMaximumPoolSize(boundedMax);
        cfg.setMinimumIdle(Math.min(4, boundedMax));
        cfg.setConnectionTimeout(Math.max(1000L, timeoutMs));
        cfg.setIdleTimeout(60_000L);
        cfg.setMaxLifetime(1_800_000L); // 30 minutes
        cfg.setLeakDetectionThreshold(15_000L); // 15 seconds
        cfg.setPoolName("qltt-hikari-" + Math.abs((url + "|" + user).hashCode() % 10000));
        cfg.addDataSourceProperty("cachePrepStmts", "true");
        cfg.addDataSourceProperty("prepStmtCacheSize", "250");
        cfg.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        return new HikariDataSource(cfg);
    }

    static int activeConnections(String url, String user) {
        String key = (url == null ? "" : url) + "|" + (user == null ? "" : user);
        HikariDataSource ds = POOLS.get(key);
        if (ds == null || ds.isClosed() || ds.getHikariPoolMXBean() == null) return 0;
        return ds.getHikariPoolMXBean().getActiveConnections();
    }

    static int totalActiveConnections() {
        int sum = 0;
        for (HikariDataSource ds : POOLS.values()) {
            if (ds != null && !ds.isClosed() && ds.getHikariPoolMXBean() != null) {
                sum += ds.getHikariPoolMXBean().getActiveConnections();
            }
        }
        return sum;
    }

    static int totalIdleConnections() {
        int sum = 0;
        for (HikariDataSource ds : POOLS.values()) {
            if (ds != null && !ds.isClosed() && ds.getHikariPoolMXBean() != null) {
                sum += ds.getHikariPoolMXBean().getIdleConnections();
            }
        }
        return sum;
    }

    static void closeAll() {
        for (HikariDataSource ds : POOLS.values()) {
            try {
                if (!ds.isClosed()) ds.close();
            } catch (Exception ignored) {
            }
        }
        POOLS.clear();
    }
}
