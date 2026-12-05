package vn.quanlythuctap.client;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public final class ClientMain {
    public static void main(String[] args) {
        ClientConfig config;
        try {
            config = ClientConfig.load(args);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null,
                    "Lỗi cấu hình kết nối Client: " + e.getMessage(),
                    "Không thể khởi động client", JOptionPane.ERROR_MESSAGE);
            return;
        }

        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            try {
                var view = new InternshipView();
                new ClientController(view, config);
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
