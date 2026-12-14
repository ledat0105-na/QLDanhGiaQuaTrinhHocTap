package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.server.model.PasswordPolicy;
import vn.quanlythuctap.server.model.Passwords;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Công cụ dòng lệnh phục hồi khẩn cấp tài khoản quản trị ({@code QUAN_TRI}) chạy trực tiếp trên máy chủ
 * (cần quyền truy cập máy chủ & thông tin kết nối CSDL, TUYỆT ĐỐI KHÔNG mở qua mạng/socket/HTTP).
 * <p>
 * Chức năng:
 * <ul>
 *   <li>Mở khóa tài khoản {@code QUAN_TRI} đang ở trạng thái {@code BI_KHOA} về {@code HOAT_DONG}.</li>
 *   <li>Tắt cờ {@code must_change_password} và cập nhật {@code password_changed_at = NOW()} khi quản trị
 *       bị kẹt vòng ép đổi mật khẩu hoặc hết hạn tuổi mật khẩu.</li>
 *   <li>Tùy chọn {@code --reset-password} để sinh mật khẩu khẩn cấp ngẫu nhiên 16 ký tự (in 1 lần ra stdout,
 *       KHÔNG ghi vào tệp nhật ký) và thu hồi toàn bộ phiên cũ trong {@code phien_dang_nhap}.</li>
 *   <li>Bắt buộc có lý do vận hành ({@code --reason}) và ghi nhật ký kiểm toán JSON có cấu trúc vào đĩa.</li>
 * </ul>
 */
public final class AdminRecoveryMain {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MIN_REASON_LENGTH = 5;

    public record RecoveryResult(
            long accountId,
            String username,
            String previousStatus,
            boolean previousMustChangePassword,
            boolean passwordReset,
            String oneTimePassword,
            Path auditLogPath
    ) {}

    private AdminRecoveryMain() {}

    public static void main(String[] args) {
        try {
            Map<String, String> opts = parseArgs(args);
            if (opts.containsKey("help") || opts.containsKey("h")) {
                printUsage();
                return;
            }
            String username = requireNonBlank(opts.get("username"), "Thiếu tham số --username=<ten_dang_nhap_quan_tri>.");
            String reason = requireNonBlank(opts.get("reason"), "Thiếu tham số --reason=\"<ly_do_phuc_hoi>\".");
            boolean resetPassword = Boolean.parseBoolean(opts.getOrDefault("reset-password", "false"));
            String dbUrl = firstNonBlank(opts.get("jdbc-url"), System.getenv("DB_URL"), "");
            String dbUser = firstNonBlank(opts.get("db-user"), System.getenv("DB_USER"), "");
            String dbPass = firstNonBlank(opts.get("db-password"), System.getenv("DB_PASSWORD"), "");
            Path auditLog = Path.of(firstNonBlank(opts.get("audit-log"), System.getenv("ADMIN_RECOVERY_LOG"),
                    "logs/admin-recovery.log"));

            if (dbUrl.isEmpty() || dbUser.isEmpty()) {
                throw new IllegalArgumentException("Thiếu cấu hình CSDL: cần DB_URL/DB_USER (hoặc --jdbc-url, --db-user).");
            }

            RecoveryResult res = recoverAdmin(dbUrl, dbUser, dbPass, username, reason, resetPassword, auditLog);
            System.out.println("PHỤC HỒI QUẢN TRỊ THÀNH CÔNG:");
            System.out.println("  Tài khoản          : " + res.username() + " (ID=" + res.accountId() + ")");
            System.out.println("  Trạng thái cũ -> mới: " + res.previousStatus() + " -> HOAT_DONG");
            System.out.println("  Ép đổi MK cũ -> mới : " + res.previousMustChangePassword() + " -> false");
            System.out.println("  Nhật ký kiểm toán   : " + res.auditLogPath().toAbsolutePath());
            if (res.passwordReset() && res.oneTimePassword() != null) {
                System.out.println("  MẬT KHẨU KHẨN CẤP (HIỂN THỊ MỘT LẦN, KHÔNG GHI LOG): " + res.oneTimePassword());
                System.out.println("  Khuyến nghị: hãy đăng nhập và đổi mật khẩu ngay sau khi vào hệ thống.");
            }
            System.out.println("  Lưu ý: nếu IP đang bị khóa tạm trong RAM của tiến trình server, hãy khởi động lại dịch vụ app hoặc đăng nhập từ IP sạch.");
        } catch (Exception e) {
            System.err.println("[ADMIN-RECOVERY ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    public static RecoveryResult recoverAdmin(
            String dbUrl,
            String dbUser,
            String dbPass,
            String targetUsername,
            String reason,
            boolean resetPassword,
            Path auditLogPath
    ) throws SQLException, IOException {
        String cleanUser = requireNonBlank(targetUsername, "Thiếu tên đăng nhập tài khoản quản trị.");
        String cleanReason = requireNonBlank(reason, "Bắt buộc nhập lý do phục hồi để ghi nhật ký kiểm toán.");
        if (cleanReason.length() < MIN_REASON_LENGTH) {
            throw new IllegalArgumentException("Lý do phục hồi quá ngắn (cần tối thiểu " + MIN_REASON_LENGTH + " ký tự).");
        }
        Path logPath = auditLogPath == null ? Path.of("logs", "admin-recovery.log") : auditLogPath;

        long accountId;
        String dbUsername;
        String role;
        String fullName;
        String email;
        String currentHash;
        String previousStatus;
        boolean previousMustChange;
        char[] generated = null;
        String oneTimePassword = null;

        try (Connection c = DriverManager.getConnection(dbUrl, dbUser, dbPass)) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement sel = c.prepareStatement(
                        "SELECT id_tai_khoan, ten_dang_nhap, ma_vai_tro, ho_ten, email, mat_khau_bam, "
                                + "trang_thai, must_change_password "
                                + "FROM tai_khoan WHERE ten_dang_nhap = ? FOR UPDATE")) {
                    sel.setString(1, cleanUser);
                    try (ResultSet rs = sel.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalArgumentException("Không tìm thấy tài khoản: " + cleanUser);
                        }
                        accountId = rs.getLong(1);
                        dbUsername = rs.getString(2);
                        role = rs.getString(3);
                        fullName = rs.getString(4);
                        email = rs.getString(5);
                        currentHash = rs.getString(6);
                        previousStatus = rs.getString(7);
                        previousMustChange = rs.getBoolean(8);
                    }
                }
                if (!cleanUser.equals(dbUsername)) {
                    throw new IllegalArgumentException("Tên đăng nhập không khớp chính xác chữ hoa/thường: " + cleanUser);
                }
                if (!"QUAN_TRI".equals(role)) {
                    throw new IllegalArgumentException(
                            "Công cụ phục hồi khẩn cấp CHỈ áp dụng cho tài khoản vai trò QUAN_TRI (tài khoản '"
                                    + dbUsername + "' có vai trò " + role + ").");
                }

                Instant now = Instant.now();
                Timestamp nowTs = Timestamp.from(now);
                if (resetPassword) {
                    generated = PasswordPolicy.generateTemporaryPassword(
                            PasswordPolicy.Context.forChange(dbUsername, fullName, email, currentHash, java.util.List.of()));
                    String newHash = Passwords.encode(generated);
                    oneTimePassword = new String(generated);
                    try (PreparedStatement upd = c.prepareStatement(
                            "UPDATE tai_khoan SET trang_thai = 'HOAT_DONG', mat_khau_bam = ?, "
                                    + "must_change_password = 0, password_changed_at = ?, failed_since_last_login = 0 "
                                    + "WHERE id_tai_khoan = ?")) {
                        upd.setString(1, newHash);
                        upd.setTimestamp(2, nowTs);
                        upd.setLong(3, accountId);
                        upd.executeUpdate();
                    }
                } else {
                    try (PreparedStatement upd = c.prepareStatement(
                            "UPDATE tai_khoan SET trang_thai = 'HOAT_DONG', "
                                    + "must_change_password = 0, password_changed_at = ?, failed_since_last_login = 0 "
                                    + "WHERE id_tai_khoan = ?")) {
                        upd.setTimestamp(1, nowTs);
                        upd.setLong(2, accountId);
                        upd.executeUpdate();
                    }
                }
                // Thu hồi mọi phiên cũ trong CSDL để buộc đăng nhập lại sạch sẽ
                try (PreparedStatement rev = c.prepareStatement(
                        "UPDATE phien_dang_nhap SET da_thu_hoi = 1 WHERE id_tai_khoan = ? AND da_thu_hoi = 0")) {
                    rev.setLong(1, accountId);
                    rev.executeUpdate();
                }
                c.commit();
            } catch (Exception e) {
                try { c.rollback(); } catch (SQLException rb) { e.addSuppressed(rb); }
                if (e instanceof SQLException sql) throw sql;
                if (e instanceof RuntimeException re) throw re;
                throw new IllegalStateException("Lỗi phục hồi tài khoản quản trị.", e);
            } finally {
                if (generated != null) Arrays.fill(generated, '\0');
            }
        }

        appendAuditRecord(logPath, accountId, dbUsername, previousStatus, previousMustChange, resetPassword, cleanReason);
        return new RecoveryResult(accountId, dbUsername, previousStatus, previousMustChange, resetPassword, oneTimePassword, logPath);
    }

    private static void appendAuditRecord(
            Path logPath,
            long accountId,
            String username,
            String previousStatus,
            boolean previousMustChange,
            boolean passwordReset,
            String reason
    ) throws IOException {
        Path parent = logPath.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);

        Map<String, Object> record = new LinkedHashMap<>();
        record.put("ts", Instant.now().toString());
        record.put("event", "ADMIN_LOCAL_RECOVERY");
        record.put("operatorOsUser", System.getProperty("user.name", "unknown"));
        record.put("host", resolveHostName());
        record.put("accountId", accountId);
        record.put("targetUsername", username);
        record.put("previousStatus", previousStatus);
        record.put("newStatus", "HOAT_DONG");
        record.put("previousMustChangePassword", previousMustChange);
        record.put("newMustChangePassword", false);
        record.put("passwordReset", passwordReset);
        record.put("reason", reason);

        String line = JSON.writeValueAsString(record) + System.lineSeparator();
        try (BufferedWriter writer = Files.newBufferedWriter(logPath, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            writer.write(line);
        }
    }

    private static String resolveHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
            return "unknown";
        }
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> out = new LinkedHashMap<>();
        if (args == null) return out;
        for (String arg : args) {
            if (arg == null || arg.isBlank()) continue;
            if (arg.startsWith("--")) {
                String body = arg.substring(2);
                int eq = body.indexOf('=');
                if (eq > 0) {
                    out.put(body.substring(0, eq).trim(), body.substring(eq + 1).trim());
                } else {
                    out.put(body.trim(), "true");
                }
            } else if ("-h".equals(arg)) {
                out.put("h", "true");
            }
        }
        return out;
    }

    private static void printUsage() {
        System.out.println("Cách dùng (chỉ chạy trực tiếp trên máy chủ có quyền truy cập DB):");
        System.out.println("  java -cp <server.jar:libs/*> vn.quanlythuctap.server.AdminRecoveryMain \\");
        System.out.println("    --username=<ten_dang_nhap_quan_tri> \\");
        System.out.println("    --reason=\"<ly_do_phuc_hoi_toi_thieu_5_ky_tu>\" \\");
        System.out.println("    [--reset-password=true] [--audit-log=logs/admin-recovery.log]");
        System.out.println("Biến môi trường CSDL: DB_URL, DB_USER, DB_PASSWORD (hoặc --jdbc-url, --db-user, --db-password).");
    }

    private static String requireNonBlank(String value, String errorMessage) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return value.trim();
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }
}
