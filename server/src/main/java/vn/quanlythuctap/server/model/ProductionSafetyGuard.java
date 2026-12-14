package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fail-closed startup guard for PRODUCTION environment (Phase 3f + Auth Hardening Mục 2):
 * refuses startup if TLS is disabled, demo mode is active, insecure JDBC flags are present,
 * any active account still uses the default demo password, or HTTP/REST port (8080) is enabled
 * in PRODUCTION (configurable to FAIL [default] or WARN via {@code REST_HTTP_GUARD_MODE}).
 */
public final class ProductionSafetyGuard {
    private static final System.Logger LOGGER = System.getLogger(ProductionSafetyGuard.class.getName());
    private static final String DEFAULT_DEMO_PASSWORD = "Demo@12345";

    public enum RestHttpGuardMode {
        FAIL,
        WARN;

        public static RestHttpGuardMode fromEnvironment() {
            String raw = System.getProperty("rest.http.guard.mode");
            if (raw == null || raw.isBlank()) {
                raw = System.getenv("REST_HTTP_GUARD_MODE");
            }
            if (raw == null || raw.isBlank()) {
                String allow = System.getProperty("allow.rest.http.in.production",
                        System.getenv("ALLOW_REST_HTTP_IN_PRODUCTION"));
                if ("true".equalsIgnoreCase(allow == null ? "" : allow.trim())) {
                    return WARN;
                }
                return FAIL;
            }
            return parse(raw);
        }

        public static RestHttpGuardMode parse(String raw) {
            if (raw == null || raw.isBlank()) return FAIL;
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "FAIL", "DENY", "BLOCK", "STRICT" -> FAIL;
                case "WARN", "WARNING", "ALLOW_WITH_WARNING" -> WARN;
                default -> throw new IllegalArgumentException(
                        "REST_HTTP_GUARD_MODE không hợp lệ (chỉ nhận FAIL hoặc WARN): " + raw);
            };
        }
    }

    private ProductionSafetyGuard() {}

    public static void validate(
            String appEnv,
            String mode,
            boolean tlsEnabled,
            String dbUrl,
            WorkflowStore store
    ) throws SQLException {
        validate(appEnv, mode, tlsEnabled, dbUrl, store, false, RestHttpGuardMode.fromEnvironment());
    }

    public static List<String> validate(
            String appEnv,
            String mode,
            boolean tlsEnabled,
            String dbUrl,
            WorkflowStore store,
            boolean httpRestEnabled,
            RestHttpGuardMode restGuardMode
    ) throws SQLException {
        List<String> warnings = new ArrayList<>();
        if (!"PRODUCTION".equalsIgnoreCase(appEnv == null ? "" : appEnv.trim())) {
            return List.of();
        }
        RestHttpGuardMode effectiveRestMode = restGuardMode == null ? RestHttpGuardMode.FAIL : restGuardMode;
        if (httpRestEnabled) {
            String msg = "CẢNH BÁO BẢO MẬT PRODUCTION: Cổng HTTP/REST (8080) đang bật. "
                    + "Kênh REST hiện chưa áp dụng must_change_password, PasswordPolicy và khóa lũy tiến như Socket 9443. "
                    + "Khuyến nghị bắt buộc: tắt cổng 8080 và chỉ vận hành UnifiedServerMain qua TLS cổng 9443.";
            if (effectiveRestMode == RestHttpGuardMode.FAIL) {
                throw new IllegalStateException(
                        msg + " (Từ chối khởi động; đặt REST_HTTP_GUARD_MODE=WARN nếu quản trị chủ động chấp nhận rủi ro.)");
            }
            LOGGER.log(System.Logger.Level.WARNING, "============================================================\n"
                    + msg + "\n============================================================");
            warnings.add(msg);
        }
        if (!tlsEnabled) {
            throw new IllegalStateException("PRODUCTION yêu cầu bật TLS (TLS_ENABLED=true).");
        }
        if ("demo".equalsIgnoreCase(mode == null ? "" : mode.trim())) {
            throw new IllegalStateException("PRODUCTION không được phép chạy chế độ demo (INTERNSHIP_MODE=demo).");
        }
        if (dbUrl != null) {
            String lower = dbUrl.toLowerCase(Locale.ROOT);
            if (lower.contains("usessl=false") || lower.contains("allowpublickeyretrieval=true")) {
                throw new IllegalStateException(
                        "PRODUCTION không cho phép useSSL=false hoặc allowPublicKeyRetrieval=true trong DB_URL.");
            }
        }
        if (store != null) {
            for (var managed : store.listManagedAccounts()) {
                if (!"HOAT_DONG".equals(managed.status())) continue;
                var acc = store.byId(managed.id());
                if (acc != null && Passwords.matches(DEFAULT_DEMO_PASSWORD.toCharArray(), acc.hash())) {
                    throw new IllegalStateException(
                            "PRODUCTION phát hiện tài khoản đang dùng mật khẩu mặc định. Hãy đổi mật khẩu trước khi khởi động.");
                }
            }
        }
        return List.copyOf(warnings);
    }
}
