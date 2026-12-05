package vn.quanlythuctap.server.model;

import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class MysqlPublicContentStore implements PublicContentStore {
    private final String url;
    private final String user;
    private final String password;
    private volatile boolean initialized;

    public MysqlPublicContentStore(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection open() throws SQLException { return DbMonitor.connect(url, user, password, "PublicContent"); }

    private void ensureTables() throws SQLException {
        if (initialized) return;
        synchronized (this) {
            if (initialized) return;
            try (Connection connection = open(); Statement statement = connection.createStatement()) {
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS anh_trang_chu (
                      id_anh BIGINT NOT NULL AUTO_INCREMENT,
                      thu_tu TINYINT NOT NULL,
                      du_lieu LONGTEXT NOT NULL,
                      cap_nhat_luc DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                      PRIMARY KEY (id_anh), UNIQUE KEY uq_anh_trang_chu_thu_tu (thu_tu)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
                statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS thong_bao_he_thong (
                      id_thong_bao BIGINT NOT NULL AUTO_INCREMENT,
                      tieu_de VARCHAR(250) NOT NULL,
                      phan_loai VARCHAR(50) NOT NULL,
                      noi_dung TEXT NOT NULL,
                      ten_tep VARCHAR(255) NULL,
                      du_lieu_tep LONGTEXT NULL,
                      id_nguoi_dang BIGINT NOT NULL,
                      ten_nguoi_dang VARCHAR(150) NOT NULL,
                      da_dang TINYINT(1) NOT NULL DEFAULT 1,
                      tao_luc DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      PRIMARY KEY (id_thong_bao),
                      KEY ix_thong_bao_he_thong_dang (da_dang, tao_luc),
                      CONSTRAINT fk_thong_bao_he_thong_tai_khoan FOREIGN KEY (id_nguoi_dang)
                        REFERENCES tai_khoan(id_tai_khoan) ON DELETE RESTRICT ON UPDATE RESTRICT
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
                    """);
            }
            initialized = true;
        }
    }

    @Override public List<String> listHeroSlides() throws SQLException {
        ensureTables();
        List<String> result = new ArrayList<>();
        try (Connection c = open(); var p = c.prepareStatement("SELECT du_lieu FROM anh_trang_chu ORDER BY thu_tu");
             var r = p.executeQuery()) {
            while (r.next()) result.add(r.getString(1));
        }
        return List.copyOf(result);
    }

    @Override public void replaceHeroSlides(List<String> imageDataUrls) throws SQLException {
        ensureTables();
        try (Connection c = open()) {
            boolean autoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try (var delete = c.prepareStatement("DELETE FROM anh_trang_chu")) {
                delete.executeUpdate();
                try (var insert = c.prepareStatement("INSERT INTO anh_trang_chu(thu_tu,du_lieu) VALUES (?,?)")) {
                    for (int i = 0; i < imageDataUrls.size(); i++) {
                        insert.setInt(1, i + 1);
                        insert.setString(2, imageDataUrls.get(i));
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                c.commit();
            } catch (SQLException error) {
                c.rollback();
                throw error;
            } finally {
                c.setAutoCommit(autoCommit);
            }
        }
    }

    @Override public List<Notice> listNotices(boolean publishedOnly) throws SQLException {
        ensureTables();
        List<Notice> notices = new ArrayList<>();
        String sql = "SELECT id_thong_bao,tieu_de,phan_loai,noi_dung,ten_tep,du_lieu_tep,ten_nguoi_dang,tao_luc " +
                "FROM thong_bao_he_thong " + (publishedOnly ? "WHERE da_dang=1 " : "") +
                "ORDER BY tao_luc DESC,id_thong_bao DESC LIMIT 100";
        try (Connection c = open(); var p = c.prepareStatement(sql); var r = p.executeQuery()) {
            while (r.next()) {
                Timestamp created = r.getTimestamp(8);
                notices.add(new Notice(r.getLong(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), r.getString(6), r.getString(7),
                        created == null ? "" : created.toLocalDateTime().toString()));
            }
        }
        return List.copyOf(notices);
    }

    @Override public Notice publishNotice(long authorId, String authorName, String title, String category,
                                          String content, String attachmentName, String attachmentDataUrl)
            throws SQLException {
        ensureTables();
        LocalDateTime created = LocalDateTime.now();
        try (Connection c = open(); var p = c.prepareStatement("""
                INSERT INTO thong_bao_he_thong(tieu_de,phan_loai,noi_dung,ten_tep,du_lieu_tep,id_nguoi_dang,ten_nguoi_dang,da_dang,tao_luc)
                VALUES(?,?,?,?,?,?,?,1,?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            p.setString(1, title); p.setString(2, category); p.setString(3, content);
            p.setString(4, attachmentName); p.setString(5, attachmentDataUrl);
            p.setLong(6, authorId); p.setString(7, authorName); p.setTimestamp(8, Timestamp.valueOf(created));
            p.executeUpdate();
            try (var keys = p.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không tạo được mã thông báo.");
                return new Notice(keys.getLong(1), title, category, content, attachmentName,
                        attachmentDataUrl, authorName, created.toString());
            }
        }
    }
}
