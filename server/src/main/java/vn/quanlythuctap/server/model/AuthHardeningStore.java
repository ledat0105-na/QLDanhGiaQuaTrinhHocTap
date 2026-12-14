package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;

/**
 * Lưu trữ trạng thái bảo mật bổ sung cho từng tài khoản:
 * cờ ép đổi mật khẩu lần đầu, thời điểm đổi mật khẩu gần nhất, lịch sử băm mật khẩu,
 * thời điểm/IP đăng nhập thành công gần nhất và số lần đăng nhập sai kể từ đó.
 */
public interface AuthHardeningStore {
    record AccountSecurityState(
            long accountId,
            boolean mustChangePassword,
            Instant passwordChangedAt,
            Instant lastLoginAt,
            String lastLoginIp,
            int failedSinceLastLogin
    ) {
        public static AccountSecurityState initial(long accountId) {
            return new AccountSecurityState(accountId, false, null, null, "", 0);
        }
    }

    /** Ảnh chụp thông tin đăng nhập gần nhất (trước phiên hiện tại) để hiển thị riêng cho chủ tài khoản. */
    record LoginInfoSnapshot(
            String lastLoginAt,
            String lastLoginIp,
            int failedSinceLastLogin
    ) {
        public static LoginInfoSnapshot empty() {
            return new LoginInfoSnapshot("", "", 0);
        }
    }

    AccountSecurityState getState(long accountId) throws SQLException;

    void setMustChangePassword(long accountId, boolean mustChange) throws SQLException;

    List<String> recentPasswordHashes(long accountId, int limit) throws SQLException;

    void recordPasswordChange(
            long accountId,
            String previousPasswordHash,
            String newPasswordHash,
            boolean mustChangeAfter,
            Instant changedAt,
            int maxHistory
    ) throws SQLException;

    void recordLoginFailure(long accountId) throws SQLException;

    /**
     * Ghi nhận đăng nhập thành công mới (cập nhật {@code last_login_at}, {@code last_login_ip},
     * đặt {@code failed_since_last_login = 0}) và trả về thông tin của lần đăng nhập thành công trước đó
     * kèm số lần đăng nhập sai đã phát sinh kể từ lần đó.
     */
    LoginInfoSnapshot recordLoginSuccess(long accountId, String remoteIp, Instant loginAt) throws SQLException;
}
