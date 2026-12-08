package vn.quanlythuctap.server.monitoring;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * JDBC-level Database Monitor with bounded concurrent connection guard.
 * Intercepts Connection / PreparedStatement / Statement calls to measure query duration,
 * slow queries, affected rows, and commit/rollback status without logging parameter values.
 */
public final class DbMonitor {
    private static final long DEFAULT_SLOW_THRESHOLD_MS = 250L;
    private static final AtomicReference<MonitoringEngine> ENGINE = new AtomicReference<>();
    private static final ThreadLocal<String> REQUEST_ID = ThreadLocal.withInitial(() -> "-");
    private static volatile int maxConnections = 32;
    private static volatile long acquireTimeoutMs = 3000L;
    private static volatile Semaphore poolPermits = new Semaphore(maxConnections);

    private DbMonitor() {}

    public static void bindEngine(MonitoringEngine engine) {
        ENGINE.set(engine);
    }

    public static synchronized void configurePool(int maxConns, long timeoutMs) {
        maxConnections = Math.max(1, maxConns);
        acquireTimeoutMs = Math.max(50L, timeoutMs);
        poolPermits = new Semaphore(maxConnections);
    }

    public static int availablePermits() {
        return poolPermits.availablePermits();
    }

    public static void setRequestId(String requestId) {
        REQUEST_ID.set((requestId == null || requestId.isBlank()) ? "-" : requestId);
    }

    public static void clearRequestId() {
        REQUEST_ID.remove();
    }

    @FunctionalInterface
    public interface SqlOpener {
        Connection open() throws SQLException;
    }

    public static Connection connect(String url, String user, String password, String module) throws SQLException {
        return connectWith(() -> {
            try {
                return DbConnectionPool.getConnection(url, user, password, maxConnections, acquireTimeoutMs);
            } catch (LinkageError ignored) {
                return DriverManager.getConnection(url, user, password);
            }
        }, module);
    }

    public static int activePoolConnections(String url, String user) {
        try {
            return DbConnectionPool.activeConnections(url, user);
        } catch (LinkageError ignored) {
            return 0;
        }
    }

    public static int totalActivePoolConnections() {
        try {
            return DbConnectionPool.totalActiveConnections();
        } catch (LinkageError ignored) {
            return 0;
        }
    }

    public static int totalIdlePoolConnections() {
        try {
            return DbConnectionPool.totalIdleConnections();
        } catch (LinkageError ignored) {
            return 0;
        }
    }

    public static void closePools() {
        try {
            DbConnectionPool.closeAll();
        } catch (LinkageError ignored) {
        }
    }

    public static Connection connectWith(SqlOpener opener, String module) throws SQLException {
        long startNs = System.nanoTime();
        Semaphore sem = poolPermits;
        boolean acquired = false;
        try {
            acquired = sem.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            SQLException ex = new SQLException("Bị gián đoạn khi chờ kết nối Database.", "08001", e);
            record(module, "CONNECT", startNs, 0, "INTERRUPTED", false, safeSqlError(ex));
            throw ex;
        }
        if (!acquired) {
            SQLException ex = new SQLException("Connection pool cạn hoặc quá thời gian chờ (" + maxConnections + " kết nối).", "08001");
            record(module, "CONNECT", startNs, 0, "POOL_EXHAUSTED", false, safeSqlError(ex));
            throw ex;
        }
        try {
            Connection raw = opener.open();
            return wrapConnection(raw, module, sem);
        } catch (SQLException e) {
            sem.release();
            record(module, "CONNECT", startNs, 0, "FAILED", false, safeSqlError(e));
            throw e;
        } catch (RuntimeException e) {
            sem.release();
            throw e;
        }
    }

    public static Connection wrapConnection(Connection raw, String module) {
        return wrapConnection(raw, module, null);
    }

    private static Connection wrapConnection(Connection raw, String module, Semaphore permitOwner) {
        if (raw == null) {
            if (permitOwner != null) permitOwner.release();
            return null;
        }
        AtomicBoolean released = new AtomicBoolean(false);
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    long startNs = System.nanoTime();
                    try {
                        Object result = method.invoke(raw, args);
                        if ("prepareStatement".equals(name) && result instanceof PreparedStatement ps && args != null && args.length > 0 && args[0] instanceof String sql) {
                            return wrapPreparedStatement(ps, raw, module, sql);
                        }
                        if ("createStatement".equals(name) && result instanceof Statement st) {
                            return wrapStatement(st, raw, module);
                        }
                        if ("commit".equals(name)) {
                            record(module, "TX_COMMIT", startNs, 0, "COMMITTED", true, "");
                        } else if ("rollback".equals(name)) {
                            record(module, "TX_ROLLBACK", startNs, 0, "ROLLED_BACK", true, "");
                        }
                        return result;
                    } catch (InvocationTargetException ite) {
                        Throwable cause = ite.getTargetException();
                        if ("commit".equals(name) || "rollback".equals(name)) {
                            record(module, "TX_" + name.toUpperCase(Locale.ROOT), startNs, 0, "FAILED", false, safeSqlError(cause));
                        }
                        throw cause;
                    } finally {
                        if ("close".equals(name) && permitOwner != null && released.compareAndSet(false, true)) {
                            permitOwner.release();
                        }
                    }
                }
        );
    }

    private static PreparedStatement wrapPreparedStatement(PreparedStatement raw, Connection conn, String module, String sql) {
        String queryType = classifySql(sql);
        return (PreparedStatement) Proxy.newProxyInstance(
                PreparedStatement.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    boolean isExec = "executeQuery".equals(name) || "executeUpdate".equals(name) || "execute".equals(name);
                    if (!isExec) {
                        try {
                            return method.invoke(raw, args);
                        } catch (InvocationTargetException ite) {
                            throw ite.getTargetException();
                        }
                    }
                    long startNs = System.nanoTime();
                    String txStatus = safeTxStatus(conn);
                    try {
                        Object result = method.invoke(raw, args);
                        int rows = (result instanceof Integer count) ? count : 0;
                        record(module, queryType, startNs, rows, txStatus, true, "");
                        return result;
                    } catch (InvocationTargetException ite) {
                        Throwable cause = ite.getTargetException();
                        record(module, queryType, startNs, 0, txStatus, false, safeSqlError(cause));
                        throw cause;
                    }
                }
        );
    }

    private static Statement wrapStatement(Statement raw, Connection conn, String module) {
        return (Statement) Proxy.newProxyInstance(
                Statement.class.getClassLoader(),
                new Class<?>[]{Statement.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    boolean isExec = "executeQuery".equals(name) || "executeUpdate".equals(name) || "execute".equals(name);
                    if (!isExec) {
                        try {
                            return method.invoke(raw, args);
                        } catch (InvocationTargetException ite) {
                            throw ite.getTargetException();
                        }
                    }
                    String sql = (args != null && args.length > 0 && args[0] instanceof String s) ? s : "";
                    String queryType = classifySql(sql);
                    long startNs = System.nanoTime();
                    String txStatus = safeTxStatus(conn);
                    try {
                        Object result = method.invoke(raw, args);
                        int rows = (result instanceof Integer count) ? count : 0;
                        record(module, queryType, startNs, rows, txStatus, true, "");
                        return result;
                    } catch (InvocationTargetException ite) {
                        Throwable cause = ite.getTargetException();
                        record(module, queryType, startNs, 0, txStatus, false, safeSqlError(cause));
                        throw cause;
                    }
                }
        );
    }

    private static void record(String module, String queryType, long startNs, int affectedRows,
                               String txStatus, boolean success, String safeError) {
        MonitoringEngine engine = ENGINE.get();
        if (engine == null) return;
        long durationMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        boolean slow = durationMs >= DEFAULT_SLOW_THRESHOLD_MS;
        engine.recordDbQuery(REQUEST_ID.get(), module, queryType, durationMs, affectedRows, txStatus, success, slow, safeError);
    }

    private static String safeTxStatus(Connection conn) {
        try {
            return conn.getAutoCommit() ? "AUTO_COMMIT" : "IN_TX";
        } catch (SQLException e) {
            return "UNKNOWN";
        }
    }

    private static String classifySql(String sql) {
        if (sql == null) return "SQL";
        String trimmed = sql.trim().toUpperCase(Locale.ROOT);
        if (trimmed.startsWith("SELECT")) return "SELECT";
        if (trimmed.startsWith("INSERT")) return "INSERT";
        if (trimmed.startsWith("UPDATE")) return "UPDATE";
        if (trimmed.startsWith("DELETE")) return "DELETE";
        return "OTHER";
    }

    private static String safeSqlError(Throwable t) {
        if (t instanceof SQLException sqlEx) {
            return "SQLState=" + sqlEx.getSQLState() + " Code=" + sqlEx.getErrorCode();
        }
        return t == null ? "DatabaseError" : t.getClass().getSimpleName();
    }
}
