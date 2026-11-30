package vn.quanlythuctap.server.model;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.util.Arrays;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

public final class PasswordTool {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(PasswordTool::show);
    }

    private static void show() {
        var password = new JPasswordField(24);
        var confirm = new JPasswordField(24);
        var form = new JPanel(new java.awt.GridLayout(0, 2, 8, 8));
        form.add(new JLabel("Mật khẩu"));
        form.add(passwordInput(password));
        form.add(new JLabel("Nhập lại mật khẩu"));
        form.add(passwordInput(confirm));

        if (JOptionPane.showConfirmDialog(null, form, "Tạo mã BCrypt",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }

        char[] value = password.getPassword();
        char[] repeated = confirm.getPassword();
        try {
            if (!Arrays.equals(value, repeated)) {
                JOptionPane.showMessageDialog(null, "Hai mật khẩu không trùng khớp.",
                        "Không thể tạo mã", JOptionPane.ERROR_MESSAGE);
                return;
            }
            showHash(Passwords.encode(value));
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(null, e.getMessage(), "Không thể tạo mã",
                    JOptionPane.ERROR_MESSAGE);
        } finally {
            Arrays.fill(value, '\0');
            Arrays.fill(repeated, '\0');
        }
    }

    private static void showHash(String hash) {
        var text = new JTextArea(hash, 3, 46);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        text.selectAll();
        var copy = new JButton("Sao chép mã");
        copy.addActionListener(event -> {
            text.copy();
            JOptionPane.showMessageDialog(null, "Đã sao chép mã BCrypt. Dán mã vào cột mat_khau_bam.",
                    "Đã sao chép", JOptionPane.INFORMATION_MESSAGE);
        });

        var panel = new JPanel(new BorderLayout(8, 8));
        panel.add(new JLabel("Dán mã này vào cột mat_khau_bam trong cơ sở dữ liệu."), BorderLayout.NORTH);
        panel.add(new JScrollPane(text), BorderLayout.CENTER);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(copy);
        panel.add(actions, BorderLayout.SOUTH);
        JOptionPane.showMessageDialog(null, panel, "Mã BCrypt", JOptionPane.INFORMATION_MESSAGE);
    }

    private static JPanel passwordInput(JPasswordField field) {
        char masked = field.getEchoChar();
        var eye = new javax.swing.JToggleButton("👁");
        eye.setToolTipText("Hiện hoặc ẩn mật khẩu");
        eye.setFocusable(false);
        eye.addActionListener(event -> field.setEchoChar(eye.isSelected() ? (char) 0 : masked));
        var input = new JPanel(new BorderLayout(4, 0));
        input.add(field, BorderLayout.CENTER);
        input.add(eye, BorderLayout.EAST);
        return input;
    }
}
