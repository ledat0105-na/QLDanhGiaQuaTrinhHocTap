package vn.quanlythuctap.server.monitoring;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Admin-only paginated Audit Log query service over existing {@code lich_su_xu_ly} (MySQL)
 * and {@link MonitoringEngine} events, with strict redaction of passwords/tokens/secrets.
 */
public final class AuditLogService {
    private static final Pattern JSON_SECRET_STRING = Pattern.compile(
            "(?i)(\"(?:password|passwd|mat_?khau|token|session_?token|reset_?token|secret|otp|authorization|cookie|api_?key)\"\\s*:\\s*\")([^\"]*)(\")");
    private static final Pattern SECRET_PAIR = Pattern.compile(
            "(?i)(password|passwd|mat_?khau|token|session_?token|reset_?token|secret|otp|authorization|cookie|api_?key)\\s*[:=]\\s*([^,\\s;\"'}]+)");
    private static final Pattern BEARER = Pattern.compile("(?i)(Bearer\\s+)[A-Za-z0-9._\\-+/=]+");

    public record AuditEntry(
            long id,
            String timestamp,
            String actor,
            String category,
            String action,
            String beforeValue,
            String afterValue,
            String detail
    ) {}

    public record AuditPage(
            List<AuditEntry> items,
            long total,
            int page,
            int pageSize,
            int totalPages
    ) {}

    private final MonitoringEngine monitoring;
    private final String dbUrl;
    private final String dbUser;
    private final String dbPass;

    public AuditLogService(MonitoringEngine monitoring, String dbUrl, String dbUser, String dbPass) {
        this.monitoring = monitoring;
        this.dbUrl = dbUrl;
        this.dbUser = dbUser;
        this.dbPass = dbPass;
    }

    public AuditPage query(Session actor, String actorFilter, String categoryFilter,
                           String fromDate, String toDate, int page, int pageSize) throws Exception {
        if (actor == null || !"QUAN_TRI".equals(actor.role())) {
            throw new BusinessException("Chỉ Quản trị viên mới được xem nhật ký thao tác hệ thống.");
        }
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(100, pageSize <= 0 ? 20 : pageSize));
        String normActor = actorFilter == null ? "" : actorFilter.trim().toLowerCase(Locale.ROOT);
        String normCat = categoryFilter == null ? "" : categoryFilter.trim().toLowerCase(Locale.ROOT);
        LocalDate from = parseDate(fromDate);
        LocalDate to = parseDate(toDate);

        if (dbUrl != null && !dbUrl.isBlank()) {
            return queryMysql(normActor, normCat, from, to, safePage, safeSize);
        }
        return queryInMemory(normActor, normCat, from, to, safePage, safeSize);
    }

    private AuditPage queryMysql(String actorFilter, String categoryFilter, LocalDate from, LocalDate to,
                                 int page, int pageSize) throws Exception {
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        List<Object> params = new ArrayList<>();
        if (!actorFilter.isEmpty()) {
            where.append(" AND (LOWER(COALESCE(t.ten_dang_nhap,'')) LIKE ? OR LOWER(COALESCE(t.ho_ten,'')) LIKE ?) ");
            String like = "%" + actorFilter + "%";
            params.add(like);
            params.add(like);
        }
        if (!categoryFilter.isEmpty()) {
            where.append(" AND (LOWER(l.buoc_xu_ly) LIKE ? OR LOWER(l.hanh_dong) LIKE ?) ");
            String like = "%" + categoryFilter + "%";
            params.add(like);
            params.add(like);
        }
        if (from != null) {
            where.append(" AND l.thoi_gian >= ? ");
            params.add(Timestamp.valueOf(from.atStartOfDay()));
        }
        if (to != null) {
            where.append(" AND l.thoi_gian < ? ");
            params.add(Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        }

        long total = 0;
        List<AuditEntry> items = new ArrayList<>();
        try (Connection c = DbMonitor.connect(dbUrl, dbUser, dbPass, "AuditLogService")) {
            String countSql = "SELECT COUNT(*) FROM lich_su_xu_ly l LEFT JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_xu_ly " + where;
            try (PreparedStatement p = bind(c, countSql, params); ResultSet r = p.executeQuery()) {
                if (r.next()) total = r.getLong(1);
            }
            String listSql = """
                    SELECT l.id_lich_su, l.thoi_gian, COALESCE(t.ten_dang_nhap, ''), COALESCE(t.ho_ten, ''),
                           l.buoc_xu_ly, l.hanh_dong, COALESCE(l.trang_thai_cu, ''), COALESCE(l.trang_thai_moi, ''),
                           COALESCE(l.ly_do, '')
                    FROM lich_su_xu_ly l
                    LEFT JOIN tai_khoan t ON t.id_tai_khoan = l.id_nguoi_xu_ly
                    """ + where + " ORDER BY l.thoi_gian DESC, l.id_lich_su DESC LIMIT ? OFFSET ?";
            List<Object> listParams = new ArrayList<>(params);
            listParams.add(pageSize);
            listParams.add(page * pageSize);
            try (PreparedStatement p = bind(c, listSql, listParams); ResultSet r = p.executeQuery()) {
                while (r.next()) {
                    String username = r.getString(3);
                    String fullName = r.getString(4);
                    String actorLabel = username.isBlank() ? fullName : (username + (fullName.isBlank() ? "" : " (" + fullName + ")"));
                    items.add(new AuditEntry(
                            r.getLong(1),
                            r.getTimestamp(2) == null ? "" : r.getTimestamp(2).toLocalDateTime().toString(),
                            actorLabel,
                            redact(r.getString(5)),
                            redact(r.getString(6)),
                            redact(r.getString(7)),
                            redact(r.getString(8)),
                            redact(r.getString(9))
                    ));
                }
            }
        }
        int totalPages = (int) Math.max(1, (total + pageSize - 1) / pageSize);
        return new AuditPage(List.copyOf(items), total, page, pageSize, totalPages);
    }

    private AuditPage queryInMemory(String actorFilter, String categoryFilter, LocalDate from, LocalDate to,
                                    int page, int pageSize) {
        List<AuditEntry> all = new ArrayList<>();
        if (monitoring != null) {
            long idx = 1;
            for (MonitoringEvent ev : monitoring.recentEvents()) {
                LocalDateTime dt = LocalDateTime.ofInstant(ev.timestamp(), ZoneId.systemDefault());
                if (from != null && dt.toLocalDate().isBefore(from)) continue;
                if (to != null && dt.toLocalDate().isAfter(to)) continue;
                String actorLabel = ev.userId() == null ? "-" : ev.userId();
                String cat = ev.eventType().name();
                String act = ev.module() == null ? "-" : ev.module();
                if (!actorFilter.isEmpty() && !actorLabel.toLowerCase(Locale.ROOT).contains(actorFilter)) continue;
                if (!categoryFilter.isEmpty()
                        && !cat.toLowerCase(Locale.ROOT).contains(categoryFilter)
                        && !act.toLowerCase(Locale.ROOT).contains(categoryFilter)) continue;
                String safeMeta = MonitoringEngine.maskSensitiveMetadata(ev.safeMetadata()).toString();
                all.add(new AuditEntry(
                        idx++,
                        dt.toString(),
                        actorLabel,
                        cat,
                        act,
                        "",
                        redact(ev.status()),
                        redact(safeMeta)
                ));
            }
        }
        all.sort(Comparator.comparing(AuditEntry::timestamp).reversed());
        long total = all.size();
        int fromIdx = Math.min(all.size(), page * pageSize);
        int toIdx = Math.min(all.size(), fromIdx + pageSize);
        int totalPages = (int) Math.max(1, (total + pageSize - 1) / pageSize);
        return new AuditPage(List.copyOf(all.subList(fromIdx, toIdx)), total, page, pageSize, totalPages);
    }

    /** Redacts any sensitive JSON fields (including nested), key=value pairs, or Bearer tokens. */
    public static String redact(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String masked = BEARER.matcher(raw).replaceAll("$1***");
        masked = JSON_SECRET_STRING.matcher(masked).replaceAll("$1***$3");
        return SECRET_PAIR.matcher(masked).replaceAll("$1=***");
    }

    private static LocalDate parseDate(String raw) throws BusinessException {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            throw new BusinessException("Định dạng ngày lọc không hợp lệ (cần yyyy-MM-dd): " + raw);
        }
    }

    private static PreparedStatement bind(Connection c, String sql, List<Object> params) throws Exception {
        PreparedStatement p = c.prepareStatement(sql);
        for (int i = 0; i < params.size(); i++) {
            p.setObject(i + 1, params.get(i));
        }
        return p;
    }
}
