package vn.quanlythuctap.client;

import javax.swing.SwingUtilities;
import javax.swing.JOptionPane;
import javax.swing.UIManager;

public final class ClientMain {
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port;
        try {
            port = args.length > 1 ? Integer.parseInt(args[1]) : 1099;
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(null, "Cổng RMI phải là số nguyên hợp lệ.",
                    "Không thể khởi động client", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String apiUrl = args.length > 2 ? args[2]
                : System.getProperty("internship.api-url", "http://" + host + ":8080");
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            try {
                var view = new InternshipView();
                new ClientController(view, host, port, apiUrl);
                view.setVisible(true);
            } catch (RuntimeException e) {
                System.getLogger(ClientMain.class.getName()).log(System.Logger.Level.ERROR,
                        "Không thể khởi tạo giao diện client", e);
                JOptionPane.showMessageDialog(null,
                        "Không thể mở giao diện. Hãy kiểm tra cấu hình Java và thử chạy lại.",
                        "Lỗi khởi động", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
