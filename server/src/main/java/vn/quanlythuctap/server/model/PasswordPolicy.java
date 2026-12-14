package vn.quanlythuctap.server.model;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Chính sách mật khẩu dùng chung cho toàn bộ luồng socket (đổi mật khẩu, đặt lại bằng OTP,
 * tạo/cập nhật tài khoản, quản trị đặt lại mật khẩu).
 * <p>
 * Ưu tiên độ dài (10–64 ký tự, tối đa 72 byte UTF-8 để BCrypt không cắt âm thầm) và danh sách chặn
 * mật khẩu phổ biến/mẫu lặp/tuần tự/thông tin cá nhân thay vì ép quy tắc ký tự cứng nhắc.
 */
public final class PasswordPolicy {
    public static final int MIN_LENGTH = 10;
    public static final int MAX_LENGTH = 64;
    public static final int MAX_UTF8_BYTES = 72;
    public static final String DEMO_DEFAULT_PASSWORD = "Demo@12345";
    public static final String EXTERNAL_BLOCKLIST_ENV = "PASSWORD_BLOCKLIST_PATH";
    public static final String EXTERNAL_BLOCKLIST_PROP = "password.blocklist.path";
    private static final String COMMON_PASSWORDS_RESOURCE = "/security/common-passwords.txt";
    private static final int MAX_EXTERNAL_ENTRIES = 500_000;

    private static final List<String> SEQUENTIAL_ALPHABETS = List.of(
            "0123456789",
            "9876543210",
            "abcdefghijklmnopqrstuvwxyz",
            "zyxwvutsrqponmlkjihgfedcba",
            "qwertyuiop",
            "poiuytrewq",
            "asdfghjkl",
            "lkjhgfdsa",
            "zxcvbnm",
            "mnbvcxz"
    );
    private static final int MIN_SEQUENTIAL_RUN = 6;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String TEMP_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String TEMP_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String TEMP_DIGITS = "23456789";
    private static final String TEMP_SYMBOLS = "!@#$%&*-_";
    private static final String TEMP_ALL = TEMP_UPPER + TEMP_LOWER + TEMP_DIGITS + TEMP_SYMBOLS;

    private static final Set<String> BUILTIN_COMMON_PASSWORDS = loadBuiltinCommonPasswords();
    private static volatile Set<String> activeCommonPasswords = loadInitialCommonPasswords();

    /** Ngữ cảnh tài khoản dùng để kiểm tra mật khẩu không trùng thông tin cá nhân hoặc lịch sử mật khẩu. */
    public record Context(
            String username,
            String fullName,
            String email,
            String currentPasswordHash,
            List<String> recentPasswordHashes
    ) {
        public Context {
            recentPasswordHashes = recentPasswordHashes == null ? List.of() : List.copyOf(recentPasswordHashes);
        }

        public static Context empty() {
            return new Context(null, null, null, null, List.of());
        }

        public static Context ofAccount(String username, String fullName, String email) {
            return new Context(username, fullName, email, null, List.of());
        }

        public static Context forChange(
                String username,
                String fullName,
                String email,
                String currentPasswordHash,
                List<String> recentPasswordHashes
        ) {
            return new Context(username, fullName, email, currentPasswordHash, recentPasswordHashes);
        }
    }

    private PasswordPolicy() {
    }

    /** Số lượng mục trong danh sách mật khẩu phổ biến đang có hiệu lực (mặc định + tệp ngoài nếu cấu hình). */
    public static int commonPasswordCount() {
        return activeCommonPasswords.size();
    }

    /** Số lượng mục trong danh sách mật khẩu phổ biến nhỏ mặc định đóng gói sẵn trong resources. */
    public static int builtinCommonPasswordCount() {
        return BUILTIN_COMMON_PASSWORDS.size();
    }

    /**
     * Nạp thêm tệp danh sách mật khẩu phổ biến lớn hơn từ ngoài repo (mỗi dòng 1 mật khẩu, UTF-8, bỏ qua dòng trống và `#`),
     * gộp cùng danh sách mặc định đóng gói sẵn. Truyền {@code null} để quay về danh sách mặc định.
     */
    public static int reloadBlocklistFromPath(java.nio.file.Path externalPath) {
        if (externalPath == null) {
            activeCommonPasswords = BUILTIN_COMMON_PASSWORDS;
            return activeCommonPasswords.size();
        }
        if (!java.nio.file.Files.isRegularFile(externalPath) || !java.nio.file.Files.isReadable(externalPath)) {
            throw new IllegalArgumentException(
                    "Không đọc được tệp danh sách mật khẩu phổ biến ngoài repo: " + externalPath);
        }
        Set<String> merged = new HashSet<>(BUILTIN_COMMON_PASSWORDS);
        int added = 0;
        try (BufferedReader reader = java.nio.file.Files.newBufferedReader(externalPath, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                merged.add(trimmed.toLowerCase(Locale.ROOT));
                added++;
                if (added >= MAX_EXTERNAL_ENTRIES) break;
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "Lỗi đọc tệp danh sách mật khẩu phổ biến ngoài repo: " + externalPath, e);
        }
        activeCommonPasswords = Collections.unmodifiableSet(merged);
        return activeCommonPasswords.size();
    }

    /** Nạp lại danh sách chặn theo system property {@code password.blocklist.path} hoặc env {@code PASSWORD_BLOCKLIST_PATH}. */
    public static int reloadBlocklistFromEnvironment() {
        String raw = System.getProperty(EXTERNAL_BLOCKLIST_PROP);
        if (raw == null || raw.isBlank()) {
            raw = System.getenv(EXTERNAL_BLOCKLIST_ENV);
        }
        if (raw == null || raw.isBlank()) {
            return reloadBlocklistFromPath(null);
        }
        return reloadBlocklistFromPath(java.nio.file.Path.of(raw.trim()));
    }

    /** Tính số byte UTF-8 của mảng ký tự mà không tạo String mới. */
    public static int utf8ByteLength(char[] chars) {
        if (chars == null || chars.length == 0) return 0;
        int bytes = 0;
        for (int i = 0; i < chars.length; i++) {
            char c = chars[i];
            if (c <= 0x7F) {
                bytes += 1;
            } else if (c <= 0x7FF) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < chars.length && Character.isLowSurrogate(chars[i + 1])) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /**
     * Kiểm tra mật khẩu theo chính sách. Ném {@link IllegalArgumentException} với thông báo tiếng Việt rõ ràng
     * nếu mật khẩu không đạt yêu cầu.
     */
    public static void validate(char[] password, Context context) {
        Context ctx = context == null ? Context.empty() : context;
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Vui lòng nhập mật khẩu.");
        }
        if (password.length < MIN_LENGTH) {
            throw new IllegalArgumentException(
                    "Mật khẩu quá ngắn: cần tối thiểu " + MIN_LENGTH + " ký tự.");
        }
        if (password.length > MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "Mật khẩu quá dài: chỉ cho phép tối đa " + MAX_LENGTH + " ký tự.");
        }
        int utf8Bytes = utf8ByteLength(password);
        if (utf8Bytes > MAX_UTF8_BYTES) {
            throw new IllegalArgumentException(
                    "Mật khẩu vượt quá giới hạn " + MAX_UTF8_BYTES + " byte UTF-8. Vui lòng rút ngắn hoặc giảm ký tự có dấu.");
        }

        boolean allWhitespace = true;
        for (char c : password) {
            if (c < 0x20 || c == 0x7F) {
                throw new IllegalArgumentException("Mật khẩu không được chứa ký tự điều khiển không hợp lệ.");
            }
            if (!Character.isWhitespace(c)) {
                allWhitespace = false;
            }
        }
        if (allWhitespace) {
            throw new IllegalArgumentException("Mật khẩu không được chỉ gồm khoảng trắng.");
        }

        String raw = new String(password);
        String lower = raw.toLowerCase(Locale.ROOT);
        String trimmedLower = lower.trim();

        if (trimmedLower.contains(DEMO_DEFAULT_PASSWORD.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Không được sử dụng mật khẩu mặc định của chế độ demo.");
        }

        if (isRepeatedOrPattern(trimmedLower)) {
            throw new IllegalArgumentException("Mật khẩu quá đơn giản (lặp ký tự hoặc mẫu lặp dễ đoán).");
        }

        if (hasSimpleSequentialRun(trimmedLower)) {
            throw new IllegalArgumentException("Mật khẩu chứa chuỗi ký tự hoặc phím bấm tuần tự dễ đoán.");
        }

        if (isCommonPassword(trimmedLower)) {
            throw new IllegalArgumentException("Mật khẩu nằm trong danh sách mật khẩu phổ biến, dễ bị dò đoán.");
        }

        checkPersonalInfo(trimmedLower, ctx);

        if (ctx.currentPasswordHash() != null && !ctx.currentPasswordHash().isBlank()
                && Passwords.matches(password, ctx.currentPasswordHash())) {
            throw new IllegalArgumentException("Mật khẩu mới không được trùng với mật khẩu hiện tại.");
        }
        for (String oldHash : ctx.recentPasswordHashes()) {
            if (oldHash != null && !oldHash.isBlank() && Passwords.matches(password, oldHash)) {
                throw new IllegalArgumentException("Mật khẩu mới không được trùng với mật khẩu đã dùng gần đây.");
            }
        }
    }

    /**
     * Sinh mật khẩu tạm ngẫu nhiên dài 16 ký tự bằng {@link SecureRandom}, đảm bảo vượt qua cả
     * {@link PasswordPolicy} và {@link Passwords#validate(char[])}.
     */
    public static char[] generateTemporaryPassword() {
        return generateTemporaryPassword(Context.empty());
    }

    public static char[] generateTemporaryPassword(Context ctx) {
        for (int attempt = 0; attempt < 20; attempt++) {
            char[] buf = new char[16];
            buf[0] = TEMP_UPPER.charAt(RANDOM.nextInt(TEMP_UPPER.length()));
            buf[1] = TEMP_UPPER.charAt(RANDOM.nextInt(TEMP_UPPER.length()));
            buf[2] = TEMP_LOWER.charAt(RANDOM.nextInt(TEMP_LOWER.length()));
            buf[3] = TEMP_LOWER.charAt(RANDOM.nextInt(TEMP_LOWER.length()));
            buf[4] = TEMP_DIGITS.charAt(RANDOM.nextInt(TEMP_DIGITS.length()));
            buf[5] = TEMP_DIGITS.charAt(RANDOM.nextInt(TEMP_DIGITS.length()));
            buf[6] = TEMP_SYMBOLS.charAt(RANDOM.nextInt(TEMP_SYMBOLS.length()));
            buf[7] = TEMP_SYMBOLS.charAt(RANDOM.nextInt(TEMP_SYMBOLS.length()));
            for (int i = 8; i < buf.length; i++) {
                buf[i] = TEMP_ALL.charAt(RANDOM.nextInt(TEMP_ALL.length()));
            }
            for (int i = buf.length - 1; i > 0; i--) {
                int j = RANDOM.nextInt(i + 1);
                char tmp = buf[i];
                buf[i] = buf[j];
                buf[j] = tmp;
            }
            try {
                validate(buf, ctx);
                return buf;
            } catch (IllegalArgumentException retry) {
                Arrays.fill(buf, '\0');
            }
        }
        throw new IllegalStateException("Không thể sinh mật khẩu tạm đáp ứng chính sách bảo mật.");
    }

    private static boolean isRepeatedOrPattern(String s) {
        if (s.isEmpty()) return true;
        Set<Character> unique = new HashSet<>();
        for (int i = 0; i < s.length(); i++) {
            unique.add(s.charAt(i));
        }
        if (unique.size() <= 2) {
            return true;
        }
        // Kiểm tra chuỗi lặp theo chu kỳ ngắn (1..4 ký tự), ví dụ "abcabcabcabc", "1234123412"
        for (int period = 1; period <= 4 && period * 2 <= s.length(); period++) {
            boolean matches = true;
            for (int i = period; i < s.length(); i++) {
                if (s.charAt(i) != s.charAt(i % period)) {
                    matches = false;
                    break;
                }
            }
            if (matches) return true;
        }
        return false;
    }

    private static boolean hasSimpleSequentialRun(String s) {
        if (s.length() < MIN_SEQUENTIAL_RUN) return false;
        for (int i = 0; i <= s.length() - MIN_SEQUENTIAL_RUN; i++) {
            String sub = s.substring(i, i + MIN_SEQUENTIAL_RUN);
            for (String seq : SEQUENTIAL_ALPHABETS) {
                if (seq.contains(sub)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isCommonPassword(String trimmedLower) {
        Set<String> blocklist = activeCommonPasswords;
        if (blocklist.contains(trimmedLower)) {
            return true;
        }
        String strippedTrailing = trimmedLower.replaceAll("[!@#$%^&*?.]+$", "");
        if (!strippedTrailing.isEmpty() && blocklist.contains(strippedTrailing)) {
            return true;
        }
        return false;
    }

    private static void checkPersonalInfo(String trimmedLower, Context ctx) {
        String asciiPass = foldAscii(trimmedLower);
        String alnumPass = asciiPass.replaceAll("[^a-z0-9]", "");

        if (ctx.username() != null && !ctx.username().isBlank()) {
            String user = foldAscii(ctx.username().trim());
            if (user.length() >= 3 && (asciiPass.contains(user) || alnumPass.contains(user.replaceAll("[^a-z0-9]", "")))) {
                throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa tên đăng nhập.");
            }
        }

        if (ctx.email() != null && !ctx.email().isBlank()) {
            String email = foldAscii(ctx.email().trim());
            if (asciiPass.contains(email)) {
                throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa địa chỉ email.");
            }
            int at = email.indexOf('@');
            if (at > 0) {
                String local = email.substring(0, at);
                String localAlnum = local.replaceAll("[^a-z0-9]", "");
                if (local.length() >= 3 && (asciiPass.contains(local)
                        || (localAlnum.length() >= 4 && alnumPass.contains(localAlnum)))) {
                    throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa địa chỉ email.");
                }
            }
        }

        if (ctx.fullName() != null && !ctx.fullName().isBlank()) {
            String foldedName = foldAscii(ctx.fullName().trim());
            String collapsedName = foldedName.replaceAll("[^a-z0-9]", "");
            if (collapsedName.length() >= 4 && alnumPass.contains(collapsedName)) {
                throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa họ tên của bạn.");
            }
            String[] rawTokens = foldedName.split("[^a-z0-9]+");
            List<String> tokens = new ArrayList<>();
            for (String tok : rawTokens) {
                if (!tok.isEmpty()) tokens.add(tok);
            }
            // Kiểm tra từng cặp 2 từ liên tiếp trong họ tên (ví dụ: "nguyenvan", "minhquan")
            for (int i = 0; i + 1 < tokens.size(); i++) {
                String pair = tokens.get(i) + tokens.get(i + 1);
                if (pair.length() >= 5 && alnumPass.contains(pair)) {
                    throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa họ tên của bạn.");
                }
            }
            // Kiểm tra từng từ có ý nghĩa (>= 5 ký tự) trong họ tên
            for (String tok : tokens) {
                if (tok.length() >= 5 && alnumPass.contains(tok)) {
                    throw new IllegalArgumentException("Mật khẩu không được trùng hoặc chứa họ tên của bạn.");
                }
            }
        }
    }

    private static String foldAscii(String input) {
        if (input == null) return "";
        String replaced = input.replace('đ', 'd').replace('Đ', 'D');
        String decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            if (Character.getType(c) != Character.NON_SPACING_MARK) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }

    private static Set<String> loadInitialCommonPasswords() {
        String raw = System.getProperty(EXTERNAL_BLOCKLIST_PROP);
        if (raw == null || raw.isBlank()) {
            raw = System.getenv(EXTERNAL_BLOCKLIST_ENV);
        }
        if (raw == null || raw.isBlank()) {
            return BUILTIN_COMMON_PASSWORDS;
        }
        try {
            java.nio.file.Path p = java.nio.file.Path.of(raw.trim());
            if (java.nio.file.Files.isRegularFile(p) && java.nio.file.Files.isReadable(p)) {
                Set<String> merged = new HashSet<>(BUILTIN_COMMON_PASSWORDS);
                int added = 0;
                try (BufferedReader reader = java.nio.file.Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                        merged.add(trimmed.toLowerCase(Locale.ROOT));
                        if (++added >= MAX_EXTERNAL_ENTRIES) break;
                    }
                }
                return Collections.unmodifiableSet(merged);
            }
        } catch (Exception ignored) {
            // Giữ fallback danh sách mặc định khi khởi tạo tĩnh; UnifiedServerMain sẽ kiểm tra tường minh khi bật biến cấu hình
        }
        return BUILTIN_COMMON_PASSWORDS;
    }

    private static Set<String> loadBuiltinCommonPasswords() {
        Set<String> set = new HashSet<>();
        set.add(DEMO_DEFAULT_PASSWORD.toLowerCase(Locale.ROOT));
        try (InputStream in = PasswordPolicy.class.getResourceAsStream(COMMON_PASSWORDS_RESOURCE)) {
            if (in != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        String trimmed = line.trim();
                        if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                        set.add(trimmed.toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (IOException ignored) {
            // Fallback vẫn giữ sẵn demo@12345 trong tập chặn
        }
        return Collections.unmodifiableSet(set);
    }
}
