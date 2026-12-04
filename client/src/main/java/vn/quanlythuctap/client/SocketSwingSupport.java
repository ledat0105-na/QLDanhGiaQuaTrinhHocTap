package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.awt.Component;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.SocketClient;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.api.SocketResponse;

/** Shared TCP Socket & SwingWorker helpers for desktop windows. */
final class SocketSwingSupport {
    private SocketSwingSupport() {}

    static JsonNode call(SocketClient client, String token, String operation, String path,
                         Map<String, String> query, Object body) throws Exception {
        SocketResponse response = client.command(operation, path, token, query, body).response();
        if (!response.ok()) {
            throw new BusinessException(response.message() == null || response.message().isBlank()
                    ? "Lỗi máy chủ (" + response.code() + ")" : response.message());
        }
        return response.data() == null ? SocketProtocol.JSON.nullNode() : response.data();
    }

    static <T> void runAsync(Component parent, JLabel status, Runnable before, Runnable after,
                             Callable<T> task, Consumer<T> onSuccess) {
        if (before != null) before.run();
        if (status != null) status.setText("Đang xử lý qua TCP Socket…");
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    T result = get();
                    if (status != null) status.setText("Hoàn tất.");
                    onSuccess.accept(result);
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    String msg = cause.getMessage() == null || cause.getMessage().isBlank()
                            ? cause.toString() : cause.getMessage();
                    if (status != null) status.setText("Lỗi: " + msg);
                    JOptionPane.showMessageDialog(parent, msg, "Không thực hiện được", JOptionPane.ERROR_MESSAGE);
                } finally {
                    if (after != null) after.run();
                }
            }
        }.execute();
    }

    static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) return "";
        JsonNode child = node.path(field);
        return child.isMissingNode() || child.isNull() ? "" : child.asText("");
    }

    static String resultStatusLabel(String status) {
        return switch (status == null ? "" : status) {
            case "CHO_XAC_NHAN_DON_VI" -> "Chờ đơn vị xác nhận (CHO_XAC_NHAN_DON_VI)";
            case "CHO_PHE_DUYET_KHOA" -> "Chờ Khoa phê duyệt (CHO_PHE_DUYET_KHOA)";
            case "CHO_GHI_NHAN" -> "Chờ Phòng Đào tạo ghi nhận (CHO_GHI_NHAN)";
            case "DA_GHI_NHAN" -> "Đã ghi nhận chính thức (DA_GHI_NHAN)";
            case "TRA_LAI" -> "Đã trả lại (TRA_LAI)";
            default -> status == null || status.isBlank() ? "Chưa tổng hợp" : status;
        };
    }
}
