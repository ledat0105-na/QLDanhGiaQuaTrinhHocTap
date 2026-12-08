package vn.quanlythuctap.server.monitoring;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Unified monitoring event model with automatic sensitive-field masking.
 */
public record MonitoringEvent(
        String eventId,
        Instant timestamp,
        String requestId,
        String clientId,
        String userId,
        EventType eventType,
        Severity severity,
        String module,
        long durationMs,
        String status,
        Map<String, String> safeMetadata
) {
    public enum EventType {
        CLIENT_CONNECTED,
        CLIENT_DISCONNECTED,
        USER_AUTHENTICATED,
        USER_LOGOUT,
        REQUEST_RECEIVED,
        REQUEST_COMPLETED,
        DATABASE_QUERY,
        DATABASE_ERROR,
        SERVER_ERROR,
        SECURITY_EVENT
    }

    public enum Severity {
        INFO,
        WARNING,
        ERROR,
        CRITICAL
    }

    public static MonitoringEvent create(
            EventType type,
            Severity severity,
            String requestId,
            String clientId,
            String userId,
            String module,
            long durationMs,
            String status,
            Map<String, String> metadata
    ) {
        return new MonitoringEvent(
                "evt-" + UUID.randomUUID().toString().substring(0, 12),
                Instant.now(),
                nonBlank(requestId, "-"),
                nonBlank(clientId, "-"),
                nonBlank(userId, "-"),
                type,
                severity == null ? Severity.INFO : severity,
                nonBlank(module, "Core"),
                Math.max(0L, durationMs),
                nonBlank(status, "OK"),
                sanitize(metadata)
        );
    }

    public static Map<String, String> sanitize(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, String> clean = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            String key = entry.getKey();
            if (key == null) continue;
            String lower = key.toLowerCase(Locale.ROOT);
            if (lower.contains("password") || lower.contains("token") || lower.contains("secret")
                    || lower.contains("authorization") || lower.contains("cookie")) {
                clean.put(key, "***MASKED***");
            } else {
                clean.put(key, entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return Collections.unmodifiableMap(clean);
    }

    private static String nonBlank(String s, String fallback) {
        return (s == null || s.isBlank()) ? fallback : s;
    }
}
