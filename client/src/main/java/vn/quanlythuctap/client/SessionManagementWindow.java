package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.JsonNode;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Cửa sổ quản lý phiên đăng nhập qua Unified Socket (9443).
 * Chỉ hiển thị mã phiên rút gọn (12 ký tự hex từ hash), KHÔNG bao giờ hiển thị token thô.
 */
public final class SessionManagementWindow extends JFrame {
    private final UnifiedSocketClient client;
    private final Session actor;
    private final DefaultTableModel model;
    private final JTable table;
    private final JTextField accountIdField;
    private final JLabel statusLabel;

    public SessionManagementWindow(UnifiedSocketClient client, Session actor) {
        super("Quản lý phiên đăng nhập · " + actor.name());
        this.client = client;
        this.actor = actor;

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(760, 440);
        setLocationRelativeTo(null);

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        top.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        accountIdField = new JTextField(String.valueOf(actor.accountId()), 8);
        if ("QUAN_TRI".equals(actor.role())) {
            top.add(new JLabel("ID tài khoản (Admin):"));
            top.add(accountIdField);
        } else {
            accountIdField.setEditable(false);
            top.add(new JLabel("Tài khoản của bạn (ID " + actor.accountId() + ")"));
        }

        JButton refreshBtn = new JButton("Làm mới");
        JButton revokeBtn = new JButton("Thu hồi phiên đã chọn");
        JButton revokeAllBtn = new JButton("Thu hồi tất cả phiên");
        top.add(refreshBtn);
        top.add(revokeBtn);
        top.add(revokeAllBtn);

        model = new DefaultTableModel(new String[]{"Mã phiên", "ID tài khoản", "Tạo lúc (UTC)", "Hết hạn (UTC)", "Trạng thái"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table = new JTable(model);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(24);

        statusLabel = new JLabel("Sẵn sàng.");
        statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));

        setLayout(new BorderLayout());
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(statusLabel, BorderLayout.SOUTH);

        refreshBtn.addActionListener(e -> reload());
        revokeBtn.addActionListener(e -> revokeSelected());
        revokeAllBtn.addActionListener(e -> revokeAll());

        reload();
    }

    private long targetAccountId() {
        if (!"QUAN_TRI".equals(actor.role())) return actor.accountId();
        try {
            long parsed = Long.parseLong(accountIdField.getText().trim());
            return parsed > 0 ? parsed : actor.accountId();
        } catch (NumberFormatException ignored) {
            return actor.accountId();
        }
    }

    public void reload() {
        statusLabel.setText("Đang tải danh sách phiên...");
        long targetId = targetAccountId();
        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                return client.send("SESSIONS_LIST", actor.token(), Map.of("accountId", targetId)).payload();
            }

            @Override
            protected void done() {
                try {
                    JsonNode data = get();
                    model.setRowCount(0);
                    JsonNode items = data.path("items");
                    if (items.isArray()) {
                        for (JsonNode item : items) {
                            model.addRow(new Object[]{
                                    item.path("sessionId").asText(""),
                                    item.path("accountId").asLong(),
                                    item.path("createdAt").asText(""),
                                    item.path("expiresAt").asText(""),
                                    item.path("current").asBoolean(false) ? "Phiên hiện tại" : "Đang hoạt động"
                            });
                        }
                    }
                    statusLabel.setText("Tổng số phiên đang hoạt động: " + model.getRowCount());
                } catch (Exception ex) {
                    statusLabel.setText("Lỗi tải phiên.");
                    JOptionPane.showMessageDialog(SessionManagementWindow.this,
                            "Không tải được danh sách phiên: " + ex.getMessage(),
                            "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void revokeSelected() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một phiên cần thu hồi.", "Thông báo", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String sessionId = String.valueOf(model.getValueAt(row, 0));
        long targetId = targetAccountId();
        int confirm = JOptionPane.showConfirmDialog(this,
                "Thu hồi phiên " + sessionId + " của tài khoản #" + targetId + "?",
                "Xác nhận thu hồi", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("accountId", targetId);
                payload.put("sessionId", sessionId);
                return client.send("SESSION_REVOKE", actor.token(), payload).payload();
            }

            @Override
            protected void done() {
                try {
                    get();
                    reload();
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(SessionManagementWindow.this,
                            "Thu hồi thất bại: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void revokeAll() {
        long targetId = targetAccountId();
        int confirm = JOptionPane.showConfirmDialog(this,
                "Thu hồi TẤT CẢ phiên đăng nhập của tài khoản #" + targetId + "?",
                "Xác nhận thu hồi tất cả", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;

        new SwingWorker<JsonNode, Void>() {
            @Override
            protected JsonNode doInBackground() throws Exception {
                return client.send("SESSION_REVOKE_ALL", actor.token(), Map.of("accountId", targetId)).payload();
            }

            @Override
            protected void done() {
                try {
                    get();
                    reload();
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(SessionManagementWindow.this,
                            "Thu hồi tất cả thất bại: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
