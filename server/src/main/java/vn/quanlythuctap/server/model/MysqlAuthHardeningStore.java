package vn.quanlythuctap.server.model;

import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Cài đặt MySQL 8 (JDBC qua HikariCP dùng chung {@link DbMonitor#connect}) của {@link AuthHardeningStore},
 * sử dụng các cột mới trên {@code tai_khoan} và bảng {@code lich_su_mat_khau} từ migration {@code V10__auth_hardening.sql}.
 */
public final class MysqlAuthHardeningStore implements AuthHardeningStore {
    private final String url;
    private final String user;
    private final String password;

    public MysqlAuthHardeningStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    @Override
    public AccountSecurityState getState(long accountId) throws SQLException {
        String sql = """
                SELECT must_change_password, password_changed_at, last_login_at,
                       COALESCE(last_login_ip, ''), failed_since_last_login
                FROM tai_khoan
                WHERE id_tai_khoan = ?
                """;
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore");
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return AccountSecurityState.initial(accountId);
                }
                Timestamp pwdChanged = rs.getTimestamp(2);
                Timestamp lastLogin = rs.getTimestamp(3);
                return new AccountSecurityState(
                        accountId,
                        rs.getBoolean(1),
                        pwdChanged == null ? null : pwdChanged.toInstant(),
                        lastLogin == null ? null : lastLogin.toInstant(),
                        rs.getString(4),
                        rs.getInt(5)
                );
            }
        }
    }

    @Override
    public void setMustChangePassword(long accountId, boolean mustChange) throws SQLException {
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE tai_khoan SET must_change_password = ? WHERE id_tai_khoan = ?")) {
            ps.setBoolean(1, mustChange);
            ps.setLong(2, accountId);
            ps.executeUpdate();
        }
    }

    @Override
    public List<String> recentPasswordHashes(long accountId, int limit) throws SQLException {
        if (limit <= 0) return List.of();
        List<String> hashes = new ArrayList<>();
        String sql = """
                SELECT mat_khau_bam
                FROM lich_su_mat_khau
                WHERE id_tai_khoan = ?
                ORDER BY tao_luc DESC, id_lich_su_mk DESC
                LIMIT ?
                """;
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore");
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, accountId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String h = rs.getString(1);
                    if (h != null && !h.isBlank()) hashes.add(h);
                }
            }
        }
        return List.copyOf(hashes);
    }

    @Override
    public void recordPasswordChange(
            long accountId,
            String previousPasswordHash,
            String newPasswordHash,
            boolean mustChangeAfter,
            Instant changedAt,
            int maxHistory
    ) throws SQLException {
        Instant effective = changedAt == null ? Instant.now() : changedAt;
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore")) {
            c.setAutoCommit(false);
            try {
                if (maxHistory > 0 && previousPasswordHash != null && !previousPasswordHash.isBlank()) {
                    try (PreparedStatement ins = c.prepareStatement(
                            "INSERT INTO lich_su_mat_khau(id_tai_khoan, mat_khau_bam, tao_luc) VALUES (?,?,?)")) {
                        ins.setLong(1, accountId);
                        ins.setString(2, previousPasswordHash);
                        ins.setTimestamp(3, Timestamp.from(effective));
                        ins.executeUpdate();
                    }
                    try (PreparedStatement prune = c.prepareStatement("""
                            DELETE FROM lich_su_mat_khau
                            WHERE id_tai_khoan = ?
                              AND id_lich_su_mk NOT IN (
                                  SELECT id_lich_su_mk FROM (
                                      SELECT id_lich_su_mk FROM lich_su_mat_khau
                                      WHERE id_tai_khoan = ?
                                      ORDER BY tao_luc DESC, id_lich_su_mk DESC
                                      LIMIT ?
                                  ) AS keep_rows
                              )
                            """)) {
                        prune.setLong(1, accountId);
                        prune.setLong(2, accountId);
                        prune.setInt(3, maxHistory);
                        prune.executeUpdate();
                    }
                }
                try (PreparedStatement upd = c.prepareStatement(
                        "UPDATE tai_khoan SET must_change_password = ?, password_changed_at = ? WHERE id_tai_khoan = ?")) {
                    upd.setBoolean(1, mustChangeAfter);
                    upd.setTimestamp(2, Timestamp.from(effective));
                    upd.setLong(3, accountId);
                    upd.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rb) { e.addSuppressed(rb); }
                throw e;
            }
        }
    }

    @Override
    public void recordLoginFailure(long accountId) throws SQLException {
        if (accountId <= 0) return;
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE tai_khoan SET failed_since_last_login = failed_since_last_login + 1 WHERE id_tai_khoan = ?")) {
            ps.setLong(1, accountId);
            ps.executeUpdate();
        }
    }

    @Override
    public LoginInfoSnapshot recordLoginSuccess(long accountId, String remoteIp, Instant loginAt) throws SQLException {
        Instant effective = loginAt == null ? Instant.now() : loginAt;
        String safeIp = safeIp(remoteIp);
        try (Connection c = DbMonitor.connect(url, user, password, "AuthHardeningStore")) {
            c.setAutoCommit(false);
            try {
                LoginInfoSnapshot previous = LoginInfoSnapshot.empty();
                try (PreparedStatement sel = c.prepareStatement(
                        "SELECT last_login_at, COALESCE(last_login_ip, ''), failed_since_last_login " +
                        "FROM tai_khoan WHERE id_tai_khoan = ? FOR UPDATE")) {
                    sel.setLong(1, accountId);
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) {
                            Timestamp prevTs = rs.getTimestamp(1);
                            previous = new LoginInfoSnapshot(
                                    prevTs == null ? "" : prevTs.toInstant().toString(),
                                    rs.getString(2),
                                    rs.getInt(3)
                            );
                        }
                    }
                }
                try (PreparedStatement upd = c.prepareStatement(
                        "UPDATE tai_khoan SET last_login_at = ?, last_login_ip = ?, failed_since_last_login = 0 " +
                        "WHERE id_tai_khoan = ?")) {
                    upd.setTimestamp(1, Timestamp.from(effective));
                    upd.setString(2, safeIp);
                    upd.setLong(3, accountId);
                    upd.executeUpdate();
                }
                c.commit();
                return previous;
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException rb) { e.addSuppressed(rb); }
                throw e;
            }
        }
    }

    private static String safeIp(String ip) {
        if (ip == null) return "";
        String trimmed = ip.trim();
        return trimmed.length() > 64 ? trimmed.substring(0, 64) : trimmed;
    }
}
