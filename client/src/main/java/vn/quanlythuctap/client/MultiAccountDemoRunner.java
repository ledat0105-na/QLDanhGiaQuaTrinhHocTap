package vn.quanlythuctap.client;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.util.List;

/**
 * Launches 15 Swing Client windows and automatically logs in all 15 demo roles
 * against the running Unified Socket Server.
 */
public final class MultiAccountDemoRunner {
    private static final List<String> ACCOUNTS_15 = List.of(
            "demo01",
            "demo_gv",
            "demo_pdt",
            "demo_ctsv",
            "demo_truongkhoa",
            "demo_phokhoa",
            "demo_admin",
            "demo_donvi",
            "demo_quanlytt",
            "demo_huongdan",
            "demo_giaovu",
            "demo_hanhchinh",
            "demo_phophongpdt",
            "demo_phophongctsv",
            "demo_bgh"
    );

    public static void main(String[] args) throws Exception {
        ClientConfig config = ClientConfig.load(args);
        System.out.printf("Đang mở 15 cửa sổ Swing Client kết nối tới %s:%d (tls=%s)...%n",
                config.serverHost(), config.serverPort(), config.tlsEnabled());

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            for (int i = 0; i < ACCOUNTS_15.size(); i++) {
                final int idx = i;
                String username = ACCOUNTS_15.get(i);
                var view = new InternshipView();
                view.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
                view.setTitle("QLTT [" + username + "]");
                view.setLocation(30 + (i % 5) * 45, 30 + (i / 5) * 55);
                new ClientController(view, config);
                view.setVisible(true);
                view.username.setText(username);
                view.password.setText("Demo@12345");
                Timer t = new Timer(150 * (idx + 1), e -> view.login.doClick());
                t.setRepeats(false);
                t.start();
            }
        });
    }
}
