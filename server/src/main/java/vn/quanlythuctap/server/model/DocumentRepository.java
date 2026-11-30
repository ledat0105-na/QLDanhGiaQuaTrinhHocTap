package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.DocumentTypes.Version;

/** Atomic aggregate per dossier. MySQL locks the parent, including first creation. */
public final class DocumentRepository {
    @FunctionalInterface public interface Change {
        List<Version> apply(List<Version> versions) throws BusinessException;
    }
    private final String url, user, password;
    private final ObjectMapper json;
    private final Map<Long, List<Version>> memory = new HashMap<>();
    private static final TypeReference<List<Version>> TYPE = new TypeReference<>() {};
    public DocumentRepository(ObjectMapper json, String url, String user, String password) {
        this.json = json; this.url = url; this.user = user; this.password = password;
    }
    public synchronized List<Version> read(long dossier) throws SQLException {
        if (url == null) return memory.getOrDefault(dossier, List.of());
        try (Connection c = DriverManager.getConnection(url, user, password)) { return read(c, dossier); }
    }
    public synchronized List<Version> change(long dossier, Change change) throws SQLException, BusinessException {
        if (url == null) {
            List<Version> next = List.copyOf(change.apply(memory.getOrDefault(dossier, List.of())));
            memory.put(dossier, next); return next;
        }
        try (Connection c = DriverManager.getConnection(url, user, password)) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement p = c.prepareStatement("SELECT id_ho_so FROM ho_so_thuc_tap WHERE id_ho_so=? FOR UPDATE")) {
                    p.setLong(1, dossier);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next()) throw new BusinessException("Không tìm thấy hồ sơ.");
                    }
                }
                List<Version> next = List.copyOf(change.apply(read(c, dossier)));
                try (PreparedStatement p = c.prepareStatement("INSERT INTO vb_document_state(id_ho_so,payload) VALUES (?,?) ON DUPLICATE KEY UPDATE payload=VALUES(payload)")) {
                    p.setLong(1, dossier); p.setString(2, encode(next)); p.executeUpdate();
                }
                c.commit(); return next;
            } catch (SQLException | BusinessException | RuntimeException e) { c.rollback(); throw e; }
        }
    }
    private List<Version> read(Connection c, long dossier) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("SELECT payload FROM vb_document_state WHERE id_ho_so=?")) {
            p.setLong(1, dossier);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) return List.of();
                try { return List.copyOf(json.readValue(r.getString(1), TYPE)); }
                catch (java.io.IOException e) { throw new SQLException("Dữ liệu văn bản không hợp lệ.", e); }
            }
        }
    }
    private String encode(List<Version> versions) throws SQLException {
        try { return json.writeValueAsString(versions); }
        catch (java.io.IOException e) { throw new SQLException("Không lưu được văn bản.", e); }
    }
}
