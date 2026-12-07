package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Fail-closed startup guard for PRODUCTION environment (Phase 3f):
 * refuses startup if TLS is disabled, demo mode is active, insecure JDBC flags are present,
 * or any active account still uses the default demo password.
 */
public final class ProductionSafetyGuard {
    private static final String DEFAULT_DEMO_PASSWORD = "Demo@12345";

    private ProductionSafetyGuard() {}

    public static void validate(
            String appEnv,
            String mode,
            boolean tlsEnabled,
            String dbUrl,
            WorkflowStore store
    ) throws SQLException {
        if (!"PRODUCTION".equalsIgnoreCase(appEnv == null ? "" : appEnv.trim())) {
            return;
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
    }
}
