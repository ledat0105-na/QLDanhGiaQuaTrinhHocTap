package vn.quanlythuctap.client.ui;

import java.net.SocketTimeoutException;
import java.util.Locale;

/**
 * Translates technical socket, rate-limit, busy-queue, and database connection timeout errors
 * into friendly Vietnamese messages for Swing dialogs and status labels.
 */
public final class SwingErrorMessages {
    public static final String MSG_RATE_LIMITED =
            "Bạn thao tác quá nhanh hoặc vượt giới hạn kết nối tạm thời. Vui lòng chờ vài giây rồi thử lại.";
    public static final String MSG_SYSTEM_BUSY =
            "Hệ thống đang bận xử lý nhiều yêu cầu cùng lúc. Vui lòng đợi vài giây rồi thử lại.";
    public static final String MSG_DB_TIMEOUT =
            "Hệ thống dữ liệu đang quá tải (hết thời gian chờ kết nối CSDL). Vui lòng thử lại sau giây lát.";
    public static final String MSG_NETWORK_TIMEOUT =
            "Không nhận được phản hồi kịp thời từ máy chủ. Vui lòng kiểm tra kết nối mạng và thử lại.";
    public static final String MSG_LOGIN_SLOWDOWN_NOTICE =
            "Phiên đăng nhập vừa bị làm chậm do hệ thống phát hiện nhiều lần thử sai từ nhiều địa chỉ IP vào tài khoản này.";

    private SwingErrorMessages() {}

    public static String formatLoginDelayedNotice(long delayMs) {
        if (delayMs <= 0L) return "";
        double sec = Math.max(0.1, delayMs / 1000.0);
        return String.format(Locale.ROOT,
                "Cảnh báo bảo mật: Đăng nhập bị làm chậm %.1f giây do phát hiện thử sai bất thường từ nhiều địa chỉ IP.",
                sec);
    }

    public static String toFriendlyMessage(Throwable error) {
        if (error == null) return "Đã xảy ra lỗi không xác định. Vui lòng thử lại.";
        Throwable cur = error;
        while (cur != null) {
            if (cur instanceof SocketTimeoutException) {
                return MSG_NETWORK_TIMEOUT;
            }
            cur = cur.getCause();
        }
        return toFriendlyMessage(null, error.getMessage());
    }

    public static String toFriendlyMessage(String errorCode, String rawMessage) {
        String code = errorCode == null ? "" : errorCode.trim().toUpperCase(Locale.ROOT);
        String msg = rawMessage == null ? "" : rawMessage.trim();
        String lower = msg.toLowerCase(Locale.ROOT);

        // 1. System busy / concurrent login queue saturation
        if (lower.contains("hệ thống đang bận")
                || lower.contains("đăng nhập cùng lúc")
                || lower.contains("hàng đợi")
                || lower.contains("vượt số luồng xử lý")) {
            return MSG_SYSTEM_BUSY;
        }

        // 2. Database connection pool / timeout errors
        if ("DATABASE_ERROR".equals(code)
                || lower.contains("connection pool")
                || lower.contains("pool_exhausted")
                || lower.contains("connection is not available")
                || lower.contains("hikaripool")
                || lower.contains("lỗi xử lý dữ liệu trên server")
                || lower.contains("quá thời gian chờ kết nối csdl")
                || lower.contains("chờ kết nối database")) {
            return MSG_DB_TIMEOUT;
        }

        // 3. Rate limiting (per-IP, login lockout, handshake flood)
        if ("RATE_LIMITED".equals(code)
                || lower.contains("rate_limited")
                || lower.contains("vượt giới hạn")
                || lower.contains("quá nhiều yêu cầu")
                || lower.contains("tạm khóa")
                || lower.contains("sai quá số lần")) {
            return MSG_RATE_LIMITED;
        }

        // 4. Generic socket timeout
        if (lower.contains("timed out") || lower.contains("read timed out") || lower.contains("connect timed out")) {
            return MSG_NETWORK_TIMEOUT;
        }

        return msg.isBlank() ? "Không thể hoàn tất thao tác lúc này. Vui lòng thử lại." : msg;
    }
}
