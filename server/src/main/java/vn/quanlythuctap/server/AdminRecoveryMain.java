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
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Công cụ dòng lệnh phục hồi khẩn cấp tài khoản quản trị ({@code QUAN_TRI}) — CHỈ CHẠY TRỰC TIẾP TRÊN MÁY CHỦ
 * CÓ QUYỀN TRUY CẬP CSDL (TUYỆT ĐỐI KHÔNG mở qua mạng/socket/HTTP và KHÔNG đóng gói vào bộ cài client
 * hay Docker production mặc định).
 * <p>
 * Quy tắc bảo mật bắt buộc:
 * <ul>
 *   <li>Thông tin kết nối CSDL ({@code DB_URL}, {@code DB_USER}, {@code DB_PASSWORD}) chỉ đọc từ biến môi trường,
 *       <b>từ chối</b> truyền qua tham số dòng lệnh để không lộ mật khẩu trong danh sách tiến trình ({@code ps}) hay lịch sử shell.</li>
 *   <li>Chỉ tác động tài khoản có vai trò {@code QUAN_TRI}; bắt buộc lý do vận hành ({@code --reason} ≥ 5 ký tự)
 *       để ghi vào nhật ký kiểm toán JSON ({@code ADMIN_RECOVERY_LOG}).</li>
 *   <li>Không bao giờ in mật khẩu ra {@code stdout}/{@code stderr} hay ghi mật khẩu vào tệp log. Nếu bật
 *       {@code --reset-password=true}, bắt buộc truyền {@code --password-out=<tep>} để ghi mật khẩu tạm vào tệp
 *       chỉ chủ sở hữu đọc được ({@code 0600} trên POSIX).</li>
 * </ul>
 */
public final class AdminRecoveryMain {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MIN_REASON_LENGTH = 5;
    private static final Set<String> FORBIDDEN_CLI_KEYS = Set.of(
            "jdbc-url", "db-url", "db-user", "db-password", "password", "pass", "p", "secret"
    );

    public record ParsedCli(
            boolean help,
            String username,
            String reason,
            boolean resetPassword,
            Path passwordOut,
            Path auditLog
    ) {}

    public record RecoveryResult(
            long accountId,
            String username,
            String previousStatus,
            boolean previousMustChangePassword,
            boolean passwordReset,
            Path passwordOutPath,
            Path auditLogPath
    ) {}

    private AdminRecoveryMain() {}

    public static void main(String[] args) {
        try {
            ParsedCli cli = parseAndValidateArgs(args);
            if (cli.help()) {
                printUsage();
                return;
            }
            String dbUrl = requireNonBlank(System.getenv("DB_URL"),
                    "Thiếu biến môi trường DB_URL (chỉ đọc từ biến môi trường, không nhận qua tham số dòng lệnh).");
            String dbUser = requireNonBlank(System.getenv("DB_USER"),
                    "Thiếu biến môi trường DB_USER (chỉ đọc từ biến môi trường, không nhận qua tham số dòng lệnh).");
            String dbPass = System.getenv("DB_PASSWORD");
            if (dbPass == null) dbPass = "";

            RecoveryResult res = recoverAdmin(
                    dbUrl, dbUser, dbPass,
                    cli.username(), cli.reason(), cli.resetPassword(), cli.passwordOut(), cli.auditLog());

            System.out.println("PHỤC HỒI QUẢN TRỊ THÀNH CÔNG:");
            System.out.println("  Tài khoản           : " + res.username() + " (ID=" + res.accountId() + ")");
            System.out.println("  Trạng thái cũ -> mới: " + res.previousStatus() + " -> HOAT_DONG");
            System.out.println("  Ép đổi MK cũ -> mới : " + res.previousMustChangePassword() + " -> false");
            System.out.println("  Nhật ký kiểm toán   : " + res.auditLogPath().toAbsolutePath());
            if (res.passwordReset() && res.passwordOutPath() != null) {
                System.out.println("  Mật khẩu khẩn cấp đã ghi riêng vào tệp hạn chế quyền đọc (KHÔNG in ra màn hình, KHÔNG ghi log): "
                        + res.passwordOutPath().toAbsolutePath());
                System.out.println("  Hãy đọc tệp này, đăng nhập đổi mật khẩu ngay và xóa tệp ngay sau đó.");
            }
            System.out.println("  Lưu ý: nếu IP đang bị khóa tạm trong RAM của server socket, hãy khởi động lại dịch vụ app hoặc đăng nhập từ IP sạch.");
        } catch (Exception e) {
            System.err.println("[ADMIN-RECOVERY ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    /** Kiểm tra chặt tham số dòng lệnh: cấm mọi tham số truyền mật khẩu/CSDL và yêu cầu --password-out khi reset mật khẩu. */
    public static ParsedCli parseAndValidateArgs(String[] args) {
        Map<String, String> opts = new LinkedHashMap<>();
        if (args != null) {
            for (String raw : args) {
                if (raw == null || raw.isBlank()) continue;
                String arg = raw.trim();
                if ("-h".equals(arg) || "--help".equals(arg)) {
                    return new ParsedCli(true, "", "", false, null, Path.of("logs", "admin-recovery.log"));
                }
                if (arg.startsWith("-p") && !arg.startsWith("--password-out")) {
                    throw new IllegalArgumentException(
                            "Không cho phép truyền thông tin/mật khẩu CSDL qua tham số dòng lệnh. Hãy dùng biến môi trường DB_URL, DB_USER, DB_PASSWORD.");
                }
                if (!arg.startsWith("--")) {
                    throw new IllegalArgumentException("Tham số không hợp lệ: " + arg);
                }
                String body = arg.substring(2);
                int eq = body.indexOf('=');
                String key = (eq > 0 ? body.substring(0, eq) : body).trim().toLowerCase(Locale.ROOT);
                String val = eq > 0 ? body.substring(eq + 1).trim() : "true";
                if (FORBIDDEN_CLI_KEYS.contains(key) || key.contains("db-") || key.contains("jdbc")) {
                    throw new IllegalArgumentException(
                            "Không cho phép truyền thông tin/mật khẩu CSDL qua tham số dòng lệnh (--"+ key
                                    + "). Hãy thiết lập biến môi trường DB_URL, DB_USER, DB_PASSWORD.");
                }
                opts.put(key, val);
            }
        }
        String username = requireNonBlank(opts.get("username"), "Thiếu tham số --username=<ten_dang_nhap_quan_tri>.");
        String reason = requireNonBlank(opts.get("reason"), "Thiếu tham số --reason=\"<ly_do_phuc_hoi>\".");
        if (reason.length() < MIN_REASON_LENGTH) {
            throw new IllegalArgumentException("Lý do phục hồi quá ngắn (cần tối thiểu " + MIN_REASON_LENGTH + " ký tự).");
        }
        boolean resetPassword = Boolean.parseBoolean(opts.getOrDefault("reset-password", "false"));
        Path passwordOut = null;
        if (resetPassword) {
            String outRaw = opts.get("password-out");
            if (outRaw == null || outRaw.isBlank()) {
                throw new IllegalArgumentException(
                        "Khi bật --reset-password=true, bắt buộc chỉ định --password-out=<duong_dan_tep> "
                                + "(mật khẩu khẩn cấp không được in ra màn hình/stdout hay log).");
            }
            passwordOut = Path.of(outRaw.trim());
        }
        String auditRaw = firstNonBlank(opts.get("audit-log"), System.getenv("ADMIN_RECOVERY_LOG"), "logs/admin-recovery.log");
        return new ParsedCli(false, username, reason, resetPassword, passwordOut, Path.of(auditRaw));
    }

    public static RecoveryResult recoverAdmin(
            String dbUrl,
            String dbUser,
            String dbPass,
            String targetUsername,
            String reason,
            boolean resetPassword,
            Path passwordOutPath,
            Path auditLogPath
    ) throws SQLException, IOException {
        String cleanUser = requireNonBlank(targetUsername, "Thiếu tên đăng nhập tài khoản quản trị.");
        String cleanReason = requireNonBlank(reason, "Bắt buộc nhập lý do phục hồi để ghi nhật ký kiểm toán.");
        if (cleanReason.length() < MIN_REASON_LENGTH) {
            throw new IllegalArgumentException("Lý do phục hồi quá ngắn (cần tối thiểu " + MIN_REASON_LENGTH + " ký tự).");
        }
        if (resetPassword && passwordOutPath == null) {
            throw new IllegalArgumentException(
                    "Bắt buộc chỉ định tệp --password-out khi đặt lại mật khẩu khẩn cấp (không in ra màn hình hay log).");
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

                Timestamp nowTs = Timestamp.from(Instant.now());
                if (resetPassword) {
                    generated = PasswordPolicy.generateTemporaryPassword(
                            PasswordPolicy.Context.forChange(dbUsername, fullName, email, currentHash, java.util.List.of()));
                    String newHash = Passwords.encode(generated);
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
                try (PreparedStatement rev = c.prepareStatement(
                        "UPDATE phien_dang_nhap SET da_thu_hoi = 1 WHERE id_tai_khoan = ? AND da_thu_hoi = 0")) {
                    rev.setLong(1, accountId);
                    rev.executeUpdate();
                }
                if (resetPassword && generated != null) {
                    writeRestrictedPasswordFile(passwordOutPath, generated);
                }
                c.commit();
            } catch (Exception e) {
                try { c.rollback(); } catch (SQLException rb) { e.addSuppressed(rb); }
                if (e instanceof SQLException sql) throw sql;
                if (e instanceof IOException io) throw io;
                if (e instanceof RuntimeException re) throw re;
                throw new IllegalStateException("Lỗi phục hồi tài khoản quản trị.", e);
            } finally {
                if (generated != null) Arrays.fill(generated, '\0');
            }
        }

        appendAuditRecord(logPath, accountId, dbUsername, previousStatus, previousMustChange, resetPassword, cleanReason);
        return new RecoveryResult(accountId, dbUsername, previousStatus, previousMustChange, resetPassword,
                resetPassword ? passwordOutPath : null, logPath);
    }

    private static void writeRestrictedPasswordFile(Path target, char[] password) throws IOException {
        if (Files.isSymbolicLink(target)) {
            throw new IllegalArgumentException("Không ghi mật khẩu khẩn cấp vào symbolic link: " + target);
        }
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        if (Files.exists(target)) {
            Files.delete(target);
        }
        Files.createFile(target);
        try {
            Files.setPosixFilePermissions(target,
                    EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ignored) {
            // Trên Windows NTFS không hỗ trợ POSIX permission API; đặt cờ chỉ đọc/ghi cho chủ sở hữu qua File API
            var f = target.toFile();
            f.setReadable(false, false);
            f.setWritable(false, false);
            f.setExecutable(false, false);
            f.setReadable(true, true);
            f.setWritable(true, true);
        }
        try (BufferedWriter w = Files.newBufferedWriter(target, StandardCharsets.UTF_8,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            w.write(password);
            w.newLine();
        }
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

    private static void printUsage() {
        System.out.println("CẢNH BÁO: CHỈ chạy trực tiếp trên máy chủ có quyền truy cập CSDL (không qua mạng).");
        System.out.println("Biến môi trường bắt buộc (KHÔNG truyền qua dòng lệnh): DB_URL, DB_USER, DB_PASSWORD.");
        System.out.println("Cách dùng:");
        System.out.println("  java -cp <server.jar:libs/*> vn.quanlythuctap.server.AdminRecoveryMain \\");
        System.out.println("    --username=<ten_dang_nhap_quan_tri> \\");
        System.out.println("    --reason=\"<ly_do_phuc_hoi_toi_thieu_5_ky_tu>\" \\");
        System.out.println("    [--reset-password=true --password-out=<tep_0600>] \\");
        System.out.println("    [--audit-log=logs/admin-recovery.log]");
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
