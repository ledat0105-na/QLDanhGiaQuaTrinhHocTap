package vn.quanlythuctap.server.monitoring;

import vn.quanlythuctap.server.monitoring.MonitoringEvent.EventType;
import vn.quanlythuctap.server.monitoring.MonitoringEvent.Severity;
import vn.quanlythuctap.server.socket.SocketEventListener;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe, bounded asynchronous Monitoring Engine.
 * Never blocks socket or database threads; maintains bounded in-memory buffers
 * and rotating disk logs with graceful error fallback.
 */
public final class MonitoringEngine implements SocketEventListener, AutoCloseable {
    public record DbQueryEntry(
            Instant timestamp,
            String requestId,
            String module,
            String queryType,
            long durationMs,
            int affectedRows,
            String txStatus,
            boolean success,
            boolean slow,
            String safeError
    ) {}

    public static final class ErrorEntry {
        public final String errorId;
        public final Instant timestamp;
        public final Severity severity;
        public final String requestId;
        public final String clientId;
        public final String username;
        public final String module;
        public final String errorCode;
        public final String exceptionType;
        public final String safeMessage;
        public final String stackTrace;
        public volatile boolean resolved;

        public ErrorEntry(
                String errorId, Instant timestamp, Severity severity, String requestId,
                String clientId, String username, String module, String errorCode,
                String exceptionType, String safeMessage, String stackTrace
        ) {
            this.errorId = errorId;
            this.timestamp = timestamp;
            this.severity = severity;
            this.requestId = requestId;
            this.clientId = clientId;
            this.username = username;
            this.module = module;
            this.errorCode = errorCode;
            this.exceptionType = exceptionType;
            this.safeMessage = safeMessage;
            this.stackTrace = stackTrace;
        }
    }

    public record MetricsSnapshot(
            long totalRequests,
            long failedRequests,
            long totalDbQueries,
            long successDbQueries,
            long failedDbQueries,
            long slowDbQueries,
            long totalErrors,
            long securityEvents,
            long droppedEvents
    ) {}

    private static final int QUEUE_CAPACITY = 2048;
    private static final int MAX_MEMORY_EVENTS = 1000;
    private static final int MAX_DB_ENTRIES = 500;
    private static final int MAX_ERROR_ENTRIES = 500;
    private static final long MAX_LOG_FILE_BYTES = 5L * 1024L * 1024L;
    private static final int MAX_LOG_ARCHIVES = 5;

    private final ArrayBlockingQueue<MonitoringEvent> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private final ConcurrentLinkedDeque<MonitoringEvent> recentEvents = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<DbQueryEntry> recentDbQueries = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<ErrorEntry> recentErrors = new ConcurrentLinkedDeque<>();

    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicLong failedRequests = new AtomicLong();
    private final AtomicLong totalDbQueries = new AtomicLong();
    private final AtomicLong successDbQueries = new AtomicLong();
    private final AtomicLong failedDbQueries = new AtomicLong();
    private final AtomicLong slowDbQueries = new AtomicLong();
    private final AtomicLong totalErrors = new AtomicLong();
    private final AtomicLong securityEvents = new AtomicLong();
    private final AtomicLong droppedEvents = new AtomicLong();

    private final Path logFile;
    private final Thread worker;
    private volatile boolean running = true;

    public MonitoringEngine() {
        this(Path.of("logs", "monitoring-events.log"));
    }

    public MonitoringEngine(Path logFile) {
        this.logFile = logFile;
        this.worker = new Thread(this::drainLoop, "monitoring-engine-worker");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    public void publish(MonitoringEvent event) {
        if (event == null || !running) return;
        if (!queue.offer(event)) {
            droppedEvents.incrementAndGet();
        }
    }

    public void recordDbQuery(
            String requestId,
            String module,
            String queryType,
            long durationMs,
            int affectedRows,
            String txStatus,
            boolean success,
            boolean slow,
            String safeError
    ) {
        totalDbQueries.incrementAndGet();
        if (success) successDbQueries.incrementAndGet();
        else failedDbQueries.incrementAndGet();
        if (slow) slowDbQueries.incrementAndGet();

        DbQueryEntry entry = new DbQueryEntry(
                Instant.now(),
                nonBlank(requestId, "-"),
                nonBlank(module, "Database"),
                nonBlank(queryType, "SQL"),
                Math.max(0L, durationMs),
                affectedRows,
                nonBlank(txStatus, "AUTO_COMMIT"),
                success,
                slow,
                safeError == null ? "" : safeError
        );
        recentDbQueries.addFirst(entry);
        while (recentDbQueries.size() > MAX_DB_ENTRIES) {
            recentDbQueries.pollLast();
        }

        publish(MonitoringEvent.create(
                success ? EventType.DATABASE_QUERY : EventType.DATABASE_ERROR,
                success ? (slow ? Severity.WARNING : Severity.INFO) : Severity.ERROR,
                requestId, "-", "-", module, durationMs,
                success ? (slow ? "SLOW" : "OK") : "ERROR",
                Map.of("queryType", entry.queryType(), "tx", entry.txStatus(), "rows", String.valueOf(affectedRows))
        ));

        if (!success) {
            recordError(Severity.ERROR, requestId, "-", "-", module, "DATABASE_ERROR",
                    "SQLException", safeError == null ? "Lỗi truy vấn cơ sở dữ liệu." : safeError, null);
        }
    }

    public void recordError(
            Severity severity,
            String requestId,
            String clientId,
            String username,
            String module,
            String errorCode,
            String exceptionType,
            String safeMessage,
            Throwable throwable
    ) {
        totalErrors.incrementAndGet();
        String trace = "";
        if (throwable != null) {
            StringWriter sw = new StringWriter();
            throwable.printStackTrace(new PrintWriter(sw));
            trace = sw.toString();
        }
        ErrorEntry entry = new ErrorEntry(
                "err-" + UUID.randomUUID().toString().substring(0, 8),
                Instant.now(),
                severity == null ? Severity.ERROR : severity,
                nonBlank(requestId, "-"),
                nonBlank(clientId, "-"),
                nonBlank(username, "-"),
                nonBlank(module, "Server"),
                nonBlank(errorCode, "INTERNAL_ERROR"),
                nonBlank(exceptionType, throwable != null ? throwable.getClass().getSimpleName() : "Error"),
                nonBlank(safeMessage, "Lỗi hệ thống."),
                trace
        );
        recentErrors.addFirst(entry);
        while (recentErrors.size() > MAX_ERROR_ENTRIES) {
            recentErrors.pollLast();
        }
    }

    public boolean markErrorResolved(String errorId) {
        if (errorId == null) return false;
        for (ErrorEntry e : recentErrors) {
            if (e.errorId.equals(errorId)) {
                e.resolved = true;
                return true;
            }
        }
        return false;
    }

    public MetricsSnapshot snapshot() {
        return new MetricsSnapshot(
                totalRequests.get(),
                failedRequests.get(),
                totalDbQueries.get(),
                successDbQueries.get(),
                failedDbQueries.get(),
                slowDbQueries.get(),
                totalErrors.get(),
                securityEvents.get(),
                droppedEvents.get()
        );
    }

    public List<MonitoringEvent> recentEvents() {
        return List.copyOf(recentEvents);
    }

    public List<DbQueryEntry> recentDbQueries() {
        return List.copyOf(recentDbQueries);
    }

    public List<ErrorEntry> recentErrors() {
        return List.copyOf(recentErrors);
    }

    public String exportErrorsCsv() {
        StringBuilder sb = new StringBuilder();
        sb.append("errorId,timestamp,severity,requestId,clientId,username,module,errorCode,exceptionType,resolved,safeMessage\n");
        for (ErrorEntry e : recentErrors) {
            sb.append(csv(e.errorId)).append(',')
              .append(csv(e.timestamp.toString())).append(',')
              .append(csv(e.severity.name())).append(',')
              .append(csv(e.requestId)).append(',')
              .append(csv(e.clientId)).append(',')
              .append(csv(e.username)).append(',')
              .append(csv(e.module)).append(',')
              .append(csv(e.errorCode)).append(',')
              .append(csv(e.exceptionType)).append(',')
              .append(e.resolved).append(',')
              .append(csv(e.safeMessage)).append('\n');
        }
        return sb.toString();
    }

    // --- SocketEventListener callbacks ---

    @Override
    public void onClientConnected(String clientId, String remoteIp) {
        publish(MonitoringEvent.create(EventType.CLIENT_CONNECTED, Severity.INFO,
                "-", clientId, "-", "SocketGateway", 0, "CONNECTED",
                Map.of("ip", nonBlank(remoteIp, "unknown"))));
    }

    @Override
    public void onClientDisconnected(String clientId, String remoteIp, String username, boolean kicked) {
        publish(MonitoringEvent.create(EventType.CLIENT_DISCONNECTED, kicked ? Severity.WARNING : Severity.INFO,
                "-", clientId, username, "SocketGateway", 0, kicked ? "KICKED" : "DISCONNECTED",
                Map.of("ip", nonBlank(remoteIp, "unknown"))));
    }

    @Override
    public void onUserAuthenticated(String clientId, String remoteIp, long accountId, String username, String role) {
        publish(MonitoringEvent.create(EventType.USER_AUTHENTICATED, Severity.INFO,
                "-", clientId, username, "Auth", 0, "AUTHENTICATED",
                Map.of("ip", nonBlank(remoteIp, "unknown"), "role", nonBlank(role, "-"))));
    }

    @Override
    public void onUserLogout(String clientId, String remoteIp, long accountId, String username) {
        publish(MonitoringEvent.create(EventType.USER_LOGOUT, Severity.INFO,
                "-", clientId, username, "Auth", 0, "LOGOUT",
                Map.of("ip", nonBlank(remoteIp, "unknown"))));
    }

    @Override
    public void onRequestReceived(String clientId, String requestId, String action, String remoteIp) {
        publish(MonitoringEvent.create(EventType.REQUEST_RECEIVED, Severity.INFO,
                requestId, clientId, "-", "Dispatcher", 0, "RECEIVED",
                Map.of("action", nonBlank(action, "-"), "ip", nonBlank(remoteIp, "unknown"))));
    }

    @Override
    public void onRequestCompleted(String clientId, String requestId, String action, long accountId,
                                   String username, long durationMs, boolean success, String errorCode) {
        totalRequests.incrementAndGet();
        if (!success) failedRequests.incrementAndGet();
        publish(MonitoringEvent.create(EventType.REQUEST_COMPLETED, success ? Severity.INFO : Severity.WARNING,
                requestId, clientId, username, "Dispatcher", durationMs,
                success ? "OK" : nonBlank(errorCode, "ERROR"),
                Map.of("action", nonBlank(action, "-"))));
    }

    @Override
    public void onSecurityEvent(String clientId, String remoteIp, String username, String detail, String errorCode) {
        securityEvents.incrementAndGet();
        publish(MonitoringEvent.create(EventType.SECURITY_EVENT, Severity.WARNING,
                "-", clientId, username, "Security", 0, nonBlank(errorCode, "SECURITY_EVENT"),
                Map.of("ip", nonBlank(remoteIp, "unknown"), "detail", nonBlank(detail, "-"))));
        recordError(Severity.WARNING, "-", clientId, username, "Security",
                nonBlank(errorCode, "SECURITY_EVENT"), "SecurityEvent", detail, null);
    }

    @Override
    public void onServerError(String clientId, String requestId, String username, String module,
                              String errorCode, String safeMessage, Throwable error) {
        Severity sev = "INTERNAL_ERROR".equals(errorCode) ? Severity.CRITICAL : Severity.ERROR;
        publish(MonitoringEvent.create(EventType.SERVER_ERROR, sev,
                requestId, clientId, username, module, 0, nonBlank(errorCode, "ERROR"),
                Map.of("message", nonBlank(safeMessage, "Lỗi hệ thống"))));
        recordError(sev, requestId, clientId, username, module, errorCode,
                error != null ? error.getClass().getSimpleName() : "ServerError", safeMessage, error);
    }

    // --- Background worker & log rotation ---

    private void drainLoop() {
        while (running || !queue.isEmpty()) {
            try {
                MonitoringEvent event = queue.poll(250, TimeUnit.MILLISECONDS);
                if (event == null) continue;
                recentEvents.addFirst(event);
                while (recentEvents.size() > MAX_MEMORY_EVENTS) {
                    recentEvents.pollLast();
                }
                writeLogSafely(event);
            } catch (InterruptedException e) {
                if (!running) break;
            } catch (Throwable ignored) {
                // Logging must never crash the monitoring worker
            }
        }
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper LOG_JSON = new com.fasterxml.jackson.databind.ObjectMapper();
    private static final java.util.regex.Pattern SENSITIVE_KEY = java.util.regex.Pattern.compile(
            "(?i)(password|passwd|mat_?khau|token|secret|otp|authorization|bearer|cookie|session)");
    private static final java.util.regex.Pattern BEARER_VALUE = java.util.regex.Pattern.compile(
            "(?i)(Bearer\\s+)[A-Za-z0-9._\\-+/=]+");

    private void writeLogSafely(MonitoringEvent event) {
        if (logFile == null) return;
        try {
            Path parent = logFile.getParent();
            if (parent != null) Files.createDirectories(parent);
            rotateIfNeeded();
            String line = formatStructuredJsonLine(event) + System.lineSeparator();
            try (BufferedWriter writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                writer.write(line);
            }
        } catch (IOException e) {
            System.err.println("[MonitoringEngine] Log write warning: " + e.getMessage());
        }
    }

    /** Formats a monitoring event as a single-line JSON record with sensitive keys/tokens redacted. */
    public static String formatStructuredJsonLine(MonitoringEvent event) throws IOException {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("ts", event.timestamp().toString());
        row.put("severity", event.severity().name());
        row.put("eventType", event.eventType().name());
        row.put("requestId", nonBlank(event.requestId(), "-"));
        row.put("clientId", nonBlank(event.clientId(), "-"));
        row.put("user", nonBlank(event.userId(), "-"));
        row.put("module", nonBlank(event.module(), "-"));
        row.put("durationMs", event.durationMs());
        row.put("status", nonBlank(event.status(), "-"));
        row.put("meta", maskSensitiveMetadata(event.safeMetadata()));
        return LOG_JSON.writeValueAsString(row);
    }

    static Map<String, String> maskSensitiveMetadata(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, String> clean = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String k = e.getKey() == null ? "" : e.getKey();
            String v = e.getValue() == null ? "" : e.getValue();
            if (SENSITIVE_KEY.matcher(k).find()) {
                clean.put(k, "***");
            } else {
                clean.put(k, BEARER_VALUE.matcher(v).replaceAll("$1***"));
            }
        }
        return clean;
    }

    private void rotateIfNeeded() throws IOException {
        if (!Files.exists(logFile) || Files.size(logFile) < MAX_LOG_FILE_BYTES) return;
        for (int i = MAX_LOG_ARCHIVES - 1; i >= 1; i--) {
            Path src = logFile.resolveSibling(logFile.getFileName() + "." + i);
            Path dst = logFile.resolveSibling(logFile.getFileName() + "." + (i + 1));
            if (Files.exists(src)) Files.move(src, dst, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        Path first = logFile.resolveSibling(logFile.getFileName() + ".1");
        Files.move(logFile, first, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static String nonBlank(String s, String fallback) {
        return (s == null || s.isBlank()) ? fallback : s;
    }

    private static String csv(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    @Override
    public void close() {
        running = false;
        worker.interrupt();
    }
}
