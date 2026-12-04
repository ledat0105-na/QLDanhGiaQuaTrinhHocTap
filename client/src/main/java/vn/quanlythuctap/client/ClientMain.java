package vn.quanlythuctap.client;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import vn.quanlythuctap.api.SocketProtocol;

public final class ClientMain {
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "127.0.0.1";
        int port;
        try {
            port = args.length > 1 ? Integer.parseInt(args[1]) : SocketProtocol.DEFAULT_PORT;
            if (port < 1 || port > 65535) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(null, "Cổng TCP Socket phải là số nguyên từ 1 đến 65535.",
                    "Không thể khởi động client", JOptionPane.ERROR_MESSAGE);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); }
            catch (Exception ignored) {}
            try {
                var view = new InternshipView();
                new ClientController(view, host, port);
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
