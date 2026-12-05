package vn.quanlythuctap.server.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.monitoring.DbMonitor;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Stores course grade snapshots and immutable workflow history. */
public final class CourseGradeRepository {
    public record History(long id, long classId, long revision, String action, long actorId,
                          LocalDateTime at, CourseGradeService.Sheet snapshot) { }

    private final ObjectMapper json;
    private final String url;
    private final String user;
    private final String password;
    private final Map<Long, CourseGradeService.Sheet> memory = new HashMap<>();
    private final Map<Long, List<History>> memoryHistory = new HashMap<>();
    private long nextHistoryId = 1;

    public CourseGradeRepository(ObjectMapper json, String url, String user, String password) {
        this.json = json;
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public synchronized CourseGradeService.Sheet read(long classId) throws SQLException {
        if (url == null) return memory.get(classId);
        try (Connection connection = DbMonitor.connect(url, user, password, "CourseGradeRepo");
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT payload FROM bang_diem_hoc_phan WHERE id_lop_hoc_phan=?")) {
            statement.setLong(1, classId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? decode(rows.getString(1)) : null;
            }
        }
    }

    public synchronized List<CourseGradeService.Sheet> list() throws SQLException {
        if (url == null) return List.copyOf(memory.values());
        List<CourseGradeService.Sheet> result = new ArrayList<>();
        try (Connection connection = DbMonitor.connect(url, user, password, "CourseGradeRepo");
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT payload FROM bang_diem_hoc_phan ORDER BY id_lop_hoc_phan");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) result.add(decode(rows.getString(1)));
        }
        return List.copyOf(result);
    }

    public synchronized CourseGradeService.Sheet save(long classId, long expectedRevision,
                                                        CourseGradeService.Sheet next,
                                                        long actorId, String action)
            throws SQLException, BusinessException {
        if (url == null) {
            CourseGradeService.Sheet old = memory.get(classId);
            checkRevision(old, expectedRevision);
            CourseGradeService.Sheet saved = next.withRevision(expectedRevision + 1);
            memory.put(classId, saved);
            memoryHistory.computeIfAbsent(classId, ignored -> new ArrayList<>()).add(
                    new History(nextHistoryId++, classId, saved.revision(), action, actorId,
                            LocalDateTime.now(), saved));
            return saved;
        }
        try (Connection connection = DbMonitor.connect(url, user, password, "CourseGradeRepo")) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement lockClass = connection.prepareStatement(
                        "SELECT id_lop_hoc_phan FROM lop_hoc_phan WHERE id_lop_hoc_phan=? FOR UPDATE")) {
                    lockClass.setLong(1, classId);
                    try (ResultSet row = lockClass.executeQuery()) {
                        if (!row.next()) throw new BusinessException("Không tìm thấy lớp học phần.");
                    }
                }
                CourseGradeService.Sheet old = null;
                try (PreparedStatement select = connection.prepareStatement(
                        "SELECT payload FROM bang_diem_hoc_phan WHERE id_lop_hoc_phan=? FOR UPDATE")) {
                    select.setLong(1, classId);
                    try (ResultSet row = select.executeQuery()) {
                        if (row.next()) old = decode(row.getString(1));
                    }
                }
                checkRevision(old, expectedRevision);
                CourseGradeService.Sheet saved = next.withRevision(expectedRevision + 1);
                String payload = json.writeValueAsString(saved);
                if (old == null) {
                    try (PreparedStatement insert = connection.prepareStatement(
                            "INSERT INTO bang_diem_hoc_phan(id_lop_hoc_phan,phien_ban,trang_thai,payload,nguoi_cap_nhat,cap_nhat_luc,cong_bo_luc) VALUES (?,?,?,?,?,CURRENT_TIMESTAMP,?)")) {
                        bind(insert, classId, saved, payload, actorId);
                        insert.executeUpdate();
                    }
                } else {
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE bang_diem_hoc_phan SET phien_ban=?,trang_thai=?,payload=?,nguoi_cap_nhat=?,cap_nhat_luc=CURRENT_TIMESTAMP,cong_bo_luc=? WHERE id_lop_hoc_phan=?")) {
                        update.setLong(1, saved.revision());
                        update.setString(2, saved.status());
                        update.setString(3, payload);
                        update.setLong(4, actorId);
                        timestamp(update, 5, saved.publishedAt());
                        update.setLong(6, classId);
                        update.executeUpdate();
                    }
                }
                try (PreparedStatement history = connection.prepareStatement(
                        "INSERT INTO lich_su_bang_diem_hoc_phan(id_lop_hoc_phan,phien_ban,hanh_dong,id_nguoi_thuc_hien,du_lieu_json) VALUES (?,?,?,?,?)")) {
                    history.setLong(1, classId);
                    history.setLong(2, saved.revision());
                    history.setString(3, action);
                    history.setLong(4, actorId);
                    history.setString(5, payload);
                    history.executeUpdate();
                }
                connection.commit();
                return saved;
            } catch (Exception error) {
                connection.rollback();
                if (error instanceof SQLException sql) throw sql;
                if (error instanceof BusinessException business) throw business;
                throw new SQLException("Không lưu được bảng điểm học phần.", error);
            }
        }
    }

    public synchronized List<History> history(long classId) throws SQLException {
        if (url == null) return List.copyOf(memoryHistory.getOrDefault(classId, List.of()));
        List<History> result = new ArrayList<>();
        try (Connection connection = DbMonitor.connect(url, user, password, "CourseGradeRepo");
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id_lich_su,phien_ban,hanh_dong,id_nguoi_thuc_hien,thoi_gian,du_lieu_json FROM lich_su_bang_diem_hoc_phan WHERE id_lop_hoc_phan=? ORDER BY id_lich_su DESC LIMIT 200")) {
            statement.setLong(1, classId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    Timestamp at = rows.getTimestamp(5);
                    result.add(new History(rows.getLong(1), classId, rows.getLong(2), rows.getString(3),
                            rows.getLong(4), at == null ? null : at.toLocalDateTime(), decode(rows.getString(6))));
                }
            }
        }
        return List.copyOf(result);
    }

    private CourseGradeService.Sheet decode(String payload) throws SQLException {
        try { return json.readValue(payload, CourseGradeService.Sheet.class); }
        catch (Exception e) { throw new SQLException("Dữ liệu bảng điểm học phần trong CSDL không hợp lệ.", e); }
    }

    private static void checkRevision(CourseGradeService.Sheet old, long expected) throws BusinessException {
        long actual = old == null ? 0 : old.revision();
        if (actual != expected) throw new BusinessException("Bảng điểm đã được người khác cập nhật. Hãy tải lại trước khi lưu.");
    }

    private static void bind(PreparedStatement p, long classId, CourseGradeService.Sheet sheet,
                             String payload, long actorId) throws SQLException {
        p.setLong(1, classId);
        p.setLong(2, sheet.revision());
        p.setString(3, sheet.status());
        p.setString(4, payload);
        p.setLong(5, actorId);
        timestamp(p, 6, sheet.publishedAt());
    }

    private static void timestamp(PreparedStatement p, int index, LocalDateTime value) throws SQLException {
        if (value == null) p.setNull(index, java.sql.Types.TIMESTAMP);
        else p.setTimestamp(index, Timestamp.valueOf(value));
    }
}
