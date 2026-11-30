package vn.quanlythuctap.server.model;

import java.nio.charset.StandardCharsets;
import org.mindrot.jbcrypt.BCrypt;

public final class Passwords {
    private static final int BCRYPT_COST = 12;
    private static final int BCRYPT_MAXIMUM_BYTES = 72;

    private Passwords() {}

    public static String encode(char[] password) {
        validate(password);
        return BCrypt.hashpw(new String(password), BCrypt.gensalt(BCRYPT_COST));
    }

    public static boolean matches(char[] password, String encoded) {
        try {
            validate(password);
            return encoded != null && BCrypt.checkpw(new String(password), encoded);
        } catch (IllegalArgumentException invalidHash) {
            return false;
        }
    }

    public static void validate(char[] password) {
        if (password == null || password.length < 8) {
            throw new IllegalArgumentException("Mật khẩu cần ít nhất 8 ký tự.");
        }
        if (new String(password).getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAXIMUM_BYTES) {
            throw new IllegalArgumentException("Mật khẩu tối đa 72 byte UTF-8.");
        }
    }
}
