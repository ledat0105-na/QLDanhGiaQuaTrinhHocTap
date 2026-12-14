package vn.quanlythuctap.server.model;

import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** JDBC-backed persistent SessionStore using table `phien_dang_nhap` (MySQL mode). */
public final class JdbcSessionStore implements SessionStore {
    private final String url;
    private final String user;
    private final String password;
    private final Clock clock;

    public JdbcSessionStore(String url, String user, String password) {
        this(url, user, password, Clock.systemUTC());
    }

    public JdbcSessionStore(String url, String user, String password, Clock clock) {
        this.url = url;
        this.user = user;
        this.password = password;
        this.clock = clock;
    }

    @Override
    public String create(long accountId, Duration ttl) {
        String token = SessionStore.generateToken256();
        String hash = SessionStore.hashToken(token);
        Instant expiresAt = clock.instant().plus(ttl);
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore")) {
            try (PreparedStatement cleanup = c.prepareStatement(
                    "DELETE FROM phien_dang_nhap WHERE het_han_luc < ? OR da_thu_hoi = 1")) {
                cleanup.setTimestamp(1, Timestamp.from(clock.instant()));
                cleanup.executeUpdate();
            }
            try (PreparedStatement insert = c.prepareStatement(
                    "INSERT INTO phien_dang_nhap(token_hash, id_tai_khoan, het_han_luc, da_thu_hoi) VALUES (?,?,?,0)")) {
                insert.setString(1, hash);
                insert.setLong(2, accountId);
                insert.setTimestamp(3, Timestamp.from(expiresAt));
                insert.executeUpdate();
            }
            return token;
        } catch (SQLException e) {
            throw new IllegalStateException("Không lưu được phiên đăng nhập vào CSDL.", e);
        }
    }

    @Override
    public Optional<Long> resolveAccountId(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        String hash = SessionStore.hashToken(token.trim());
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id_tai_khoan, het_han_luc, da_thu_hoi FROM phien_dang_nhap WHERE token_hash = ?")) {
            ps.setString(1, hash);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                if (rs.getBoolean(3)) return Optional.empty();
                Instant expiresAt = rs.getTimestamp(2).toInstant();
                if (!expiresAt.isAfter(clock.instant())) return Optional.empty();
                return Optional.of(rs.getLong(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Không tra cứu được phiên đăng nhập.", e);
        }
    }

    @Override
    public void revoke(String token) {
        if (token == null || token.isBlank()) return;
        String hash = SessionStore.hashToken(token.trim());
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE phien_dang_nhap SET da_thu_hoi = 1 WHERE token_hash = ?")) {
            ps.setString(1, hash);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Không thu hồi được phiên đăng nhập.", e);
        }
    }

    @Override
    public void revokeAllForAccount(long accountId) {
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE phien_dang_nhap SET da_thu_hoi = 1 WHERE id_tai_khoan = ?")) {
            ps.setLong(1, accountId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Không thu hồi được các phiên đăng nhập của tài khoản.", e);
        }
    }

    @Override
    public void revokeOtherSessions(long accountId, String keepRawToken) {
        if (keepRawToken == null || keepRawToken.isBlank()) {
            revokeAllForAccount(accountId);
            return;
        }
        String keepHash = SessionStore.hashToken(keepRawToken.trim());
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE phien_dang_nhap SET da_thu_hoi = 1 " +
                     "WHERE id_tai_khoan = ? AND da_thu_hoi = 0 AND token_hash <> ?")) {
            ps.setLong(1, accountId);
            ps.setString(2, keepHash);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Không thu hồi được các phiên đăng nhập khác của tài khoản.", e);
        }
    }

    @Override
    public List<SessionInfo> listActiveSessions(long accountId, String currentToken) {
        String currentHash = (currentToken == null || currentToken.isBlank())
                ? ""
                : SessionStore.hashToken(currentToken.trim());
        List<SessionInfo> items = new ArrayList<>();
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "SELECT token_hash, tao_luc, het_han_luc FROM phien_dang_nhap " +
                     "WHERE id_tai_khoan = ? AND da_thu_hoi = 0 AND het_han_luc > ? ORDER BY tao_luc DESC")) {
            ps.setLong(1, accountId);
            ps.setTimestamp(2, Timestamp.from(clock.instant()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String hash = rs.getString(1);
                    Timestamp created = rs.getTimestamp(2);
                    Timestamp expires = rs.getTimestamp(3);
                    items.add(new SessionInfo(
                            SessionStore.shortSessionId(hash),
                            accountId,
                            created == null ? "" : created.toInstant().toString(),
                            expires == null ? "" : expires.toInstant().toString(),
                            hash != null && hash.equals(currentHash)
                    ));
                }
            }
            return items;
        } catch (SQLException e) {
            throw new IllegalStateException("Không đọc được danh sách phiên đăng nhập.", e);
        }
    }

    @Override
    public boolean revokeBySessionId(long accountId, String sessionIdPrefix) {
        if (!SessionStore.isValidSessionIdPrefix(sessionIdPrefix)) return false;
        String prefix = sessionIdPrefix.trim().toLowerCase(Locale.ROOT);
        try (Connection c = DbMonitor.connect(url, user, password, "SessionStore");
             PreparedStatement ps = c.prepareStatement(
                     "UPDATE phien_dang_nhap SET da_thu_hoi = 1 " +
                     "WHERE id_tai_khoan = ? AND da_thu_hoi = 0 AND token_hash LIKE ?")) {
            ps.setLong(1, accountId);
            ps.setString(2, prefix + "%");
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Không thu hồi được phiên đăng nhập theo mã phiên.", e);
        }
    }
}
