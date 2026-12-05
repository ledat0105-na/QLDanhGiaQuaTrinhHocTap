package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.*;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.GradeTypes.Sheet;
import vn.quanlythuctap.server.monitoring.DbMonitor;

/** Atomic grading aggregate per round/advisor, with optimistic revision checks in the service. */
public final class GradeRepository {
    @FunctionalInterface public interface Change { Sheet apply(Sheet old) throws Exception; }
    private final ObjectMapper json;
    private final String url, user, password;
    private final Map<String, Sheet> memory = new HashMap<>();
    public GradeRepository(ObjectMapper json, String url, String user, String password) {
        this.json = json; this.url = url; this.user = user; this.password = password;
    }
    public synchronized Sheet read(long round, long advisor) throws Exception {
        if (url == null) return memory.getOrDefault(round + ":" + advisor, Sheet.empty());
        try (Connection c = DbMonitor.connect(url, user, password, "GradeRepo")) { return read(c, round, advisor); }
    }
    public synchronized Sheet change(long round, long advisor, Change change) throws Exception {
        if (url == null) {
            Sheet next = change.apply(read(round, advisor)); memory.put(round + ":" + advisor, next); return next;
        }
        try (Connection c = DbMonitor.connect(url, user, password, "GradeRepo")) {
            c.setAutoCommit(false);
            try {
                // The parent lock also serializes creation when no aggregate row exists yet.
                try (PreparedStatement p = c.prepareStatement("SELECT id_dot FROM ke_hoach_va_dot_thuc_tap WHERE id_dot=? FOR UPDATE")) {
                    p.setLong(1, round);
                    try (ResultSet r = p.executeQuery()) {
                        if (!r.next()) throw new BusinessException("Không tìm thấy đợt thực tập.");
                    }
                }
                // Serialize assignment/status changes for existing dossiers during validation and save.
                try (PreparedStatement p = c.prepareStatement("SELECT h.id_ho_so FROM ho_so_thuc_tap h JOIN xet_dieu_kien x ON x.id_xet=h.id_xet WHERE x.id_dot=? FOR UPDATE")) {
                    p.setLong(1, round);
                    try (ResultSet r = p.executeQuery()) { while (r.next()) { /* Hold row locks until commit. */ } }
                }
                Sheet next = change.apply(read(c, round, advisor));
                try (PreparedStatement p = c.prepareStatement("INSERT INTO hai_grade_state(id_dot,id_gvhd,payload) VALUES (?,?,?) ON DUPLICATE KEY UPDATE payload=VALUES(payload)")) {
                    p.setLong(1, round); p.setLong(2, advisor); p.setString(3, json.writeValueAsString(next)); p.executeUpdate();
                }
                c.commit(); return next;
            } catch (Exception e) { c.rollback(); throw e; }
        }
    }
    private Sheet read(Connection c, long round, long advisor) throws Exception {
        try (PreparedStatement p = c.prepareStatement("SELECT payload FROM hai_grade_state WHERE id_dot=? AND id_gvhd=?")) {
            p.setLong(1, round); p.setLong(2, advisor);
            try (ResultSet r = p.executeQuery()) { return r.next() ? json.readValue(r.getString(1), Sheet.class) : Sheet.empty(); }
        }
    }
}
