package vn.quanlythuctap.client;

import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.SwingErrorMessages;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Hộp thoại đổi mật khẩu an toàn cho Swing client:
 * dùng {@link JPasswordField} và {@code char[]}, xóa trắng mảng ký tự sau khi gửi,
 * không ghi mật khẩu ra console/log và không lưu xuống đĩa.
 * Hỗ trợ chế độ bắt buộc đổi mật khẩu lần đầu (chặn vào cửa sổ chính cho tới khi đổi xong).
 */
final class ChangePasswordDialog extends JDialog {
    final JPasswordField currentField = new JPasswordField(22);
    final JPasswordField newField = new JPasswordField(22);
    final JPasswordField confirmField = new JPasswordField(22);
    final JButton submitBtn = new JButton("Đổi mật khẩu");
    final JButton cancelBtn;
    final JLabel errorLabel = new JLabel(" ");

    private final UnifiedSocketClient socket;
    private final String token;
    private final boolean forced;
    private boolean changed;

    ChangePasswordDialog(Window owner, UnifiedSocketClient socket, String token, boolean forced) {
        super(owner, forced ? "Bắt buộc đổi mật khẩu" : "Đổi mật khẩu tài khoản", ModalityType.APPLICATION_MODAL);
        UiTheme.installGlobalDefaults();
        this.socket = socket;
        this.token = token;
        this.forced = forced;
        this.cancelBtn = new JButton(forced ? "Đăng xuất & đóng" : "Hủy");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(10, 10));
        getContentPane().setBackground(UiTheme.BG_APP);

        var body = new JPanel(new GridBagLayout());
        body.setBackground(UiTheme.BG_CARD);
        body.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));

        UiTheme.styleInput(currentField);
        UiTheme.styleInput(newField);
        UiTheme.styleInput(confirmField);
        UiTheme.stylePrimaryButton(submitBtn);
        UiTheme.styleSecondaryButton(cancelBtn);

        var c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;

        int row = 0;
        if (forced) {
            var notice = new JLabel("<html><body style='width:380px'>"
                    + "<b>Yêu cầu đổi mật khẩu bắt buộc:</b> Phiên đăng nhập đang ở chế độ hạn chế. "
                    + "Vui lòng đổi sang mật khẩu mới trước khi vào hệ thống."
                    + "</body></html>");
            notice.setForeground(new Color(180, 83, 9));
            c.gridy = row++;
            c.insets = new Insets(0, 0, 10, 0);
            body.add(notice, c);
        }

        var policyHint = new JLabel("<html><body style='width:380px'>"
                + "Mật khẩu mới dài 10–64 ký tự (tối đa 72 byte UTF-8), không trùng tên đăng nhập/họ tên/email, "
                + "không dùng mật khẩu phổ biến, chuỗi lặp/tuần tự hoặc 5 mật khẩu gần nhất."
                + "</body></html>");
        policyHint.setForeground(UiTheme.TEXT_SECONDARY);
        c.gridy = row++;
        c.insets = new Insets(0, 0, 12, 0);
        body.add(policyHint, c);

        c.gridy = row++;
        c.insets = new Insets(0, 0, 8, 0);
        body.add(new vn.quanlythuctap.client.ui.LabeledField("Mật khẩu hiện tại", maskedInput(currentField)), c);

        c.gridy = row++;
        body.add(new vn.quanlythuctap.client.ui.LabeledField("Mật khẩu mới", maskedInput(newField)), c);

        c.gridy = row++;
        body.add(new vn.quanlythuctap.client.ui.LabeledField("Xác nhận mật khẩu mới", maskedInput(confirmField)), c);

        errorLabel.setForeground(new Color(185, 28, 28));
        c.gridy = row++;
        c.insets = new Insets(4, 0, 4, 0);
        body.add(errorLabel, c);

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        actions.setBackground(UiTheme.BG_APP);
        actions.add(cancelBtn);
        actions.add(submitBtn);

        add(body, BorderLayout.CENTER);
        add(actions, BorderLayout.SOUTH);

        submitBtn.addActionListener(e -> submit());
        cancelBtn.addActionListener(e -> {
            clearAllFields();
            dispose();
        });
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                clearAllFields();
            }
        });

        getRootPane().setDefaultButton(submitBtn);
        pack();
        setMinimumSize(new Dimension(460, forced ? 390 : 350));
        setLocationRelativeTo(owner);
    }

    boolean isChanged() {
        return changed;
    }

    private void submit() {
        char[] current = currentField.getPassword();
        char[] next = newField.getPassword();
        char[] confirm = confirmField.getPassword();

        if (current.length == 0 || next.length == 0 || confirm.length == 0) {
            wipe(current, next, confirm);
            showInlineError("Vui lòng nhập đầy đủ mật khẩu hiện tại, mật khẩu mới và xác nhận.");
            return;
        }
        if (!Arrays.equals(next, confirm)) {
            wipe(current, next, confirm);
            confirmField.setText("");
            showInlineError("Xác nhận mật khẩu mới không khớp.");
            return;
        }
        Arrays.fill(confirm, '\0');

        setBusy(true);
        errorLabel.setText("Đang cập nhật mật khẩu...");
        errorLabel.setForeground(UiTheme.TEXT_SECONDARY);

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                try {
                    socket.send("AUTH_CHANGE_PASSWORD", token, Map.of(
                            "currentPassword", new String(current),
                            "newPassword", new String(next)
                    ));
                    return null;
                } finally {
                    wipe(current, next);
                }
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    get();
                    clearAllFields();
                    changed = true;
                    if (!forced) {
                        JOptionPane.showMessageDialog(ChangePasswordDialog.this,
                                "Đổi mật khẩu thành công. Các phiên đăng nhập khác của tài khoản đã được thu hồi.",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    }
                    dispose();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    showInlineError("Thao tác bị gián đoạn.");
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    showInlineError(SwingErrorMessages.toFriendlyMessage(cause));
                }
            }
        }.execute();
    }

    private void showInlineError(String message) {
        errorLabel.setForeground(new Color(185, 28, 28));
        errorLabel.setText("<html><body style='width:380px'>" + escapeHtml(message) + "</body></html>");
    }

    private void setBusy(boolean busy) {
        submitBtn.setEnabled(!busy);
        cancelBtn.setEnabled(!busy);
        currentField.setEnabled(!busy);
        newField.setEnabled(!busy);
        confirmField.setEnabled(!busy);
    }

    private void clearAllFields() {
        currentField.setText("");
        newField.setText("");
        confirmField.setText("");
    }

    private static void wipe(char[]... arrays) {
        for (char[] arr : arrays) {
            if (arr != null) Arrays.fill(arr, '\0');
        }
    }

    private static JPanel maskedInput(JPasswordField field) {
        char masked = field.getEchoChar();
        var toggle = new JToggleButton("👁");
        toggle.setToolTipText("Hiện hoặc ẩn mật khẩu");
        toggle.setFocusable(false);
        toggle.addActionListener(event -> field.setEchoChar(toggle.isSelected() ? (char) 0 : masked));
        var box = new JPanel(new BorderLayout(4, 0));
        box.setOpaque(false);
        box.add(field, BorderLayout.CENTER);
        box.add(toggle, BorderLayout.EAST);
        return box;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
