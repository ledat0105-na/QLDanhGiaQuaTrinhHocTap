package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/** Replaces the raw JOptionPane with a titled dialog that uses the standard button kinds. */
public final class UiDialog {
    private UiDialog() {}

    public static void info(Component parent, String title, String message) {
        show(parent, title, Icons.info(32, UiTheme.PRIMARY), body(message), "Đã hiểu", null, false);
    }

    public static void warn(Component parent, String title, String message) {
        show(parent, title, Icons.warning(32, UiTheme.WARNING), body(message), "Đã hiểu", null, false);
    }

    public static void error(Component parent, String title, String message) {
        show(parent, title, Icons.error(32, UiTheme.DANGER), body(message), "Đóng", null, false);
    }

    public static boolean confirm(Component parent, String title, String message, String okText, boolean danger) {
        Icon icon = danger ? Icons.warning(32, UiTheme.DANGER) : Icons.info(32, UiTheme.PRIMARY);
        return show(parent, title, icon, body(message), okText, "Hủy", danger);
    }

    /** Shows arbitrary content (for example a form) and returns true when the user accepts. */
    public static boolean form(Component parent, String title, JComponent content, String okText) {
        return show(parent, title, null, content, okText, "Hủy", false);
    }

    private static JComponent body(String message) {
        JTextArea area = new JTextArea(message == null ? "" : message);
        area.setEditable(false);
        area.setOpaque(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(UiTheme.FONT_BODY);
        area.setForeground(UiTheme.TEXT_SECONDARY);
        area.setFocusable(false);
        int lines = 1;
        for (String part : area.getText().split("\n", -1)) lines += Math.max(0, part.length() / 44);
        area.setColumns(40);
        area.setRows(Math.max(2, Math.min(12, lines + area.getText().split("\n", -1).length - 1)));
        return area;
    }

    private static boolean show(Component parent, String title, Icon icon, JComponent body,
                                String okText, String cancelText, boolean danger) {
        Window owner = parent == null ? null
                : parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        boolean[] accepted = {false};

        JPanel head = new JPanel(new BorderLayout(UiTheme.SP_2, 0));
        head.setOpaque(false);
        JLabel heading = new JLabel(title);
        heading.setFont(UiTheme.FONT_SUBTITLE.deriveFont(17f));
        heading.setForeground(UiTheme.TEXT_PRIMARY);
        if (icon != null) head.add(new JLabel(icon), BorderLayout.WEST);
        head.add(heading, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, UiTheme.SP_1, 0));
        buttons.setOpaque(false);
        if (cancelText != null) {
            JButton cancel = UiTheme.styleSecondaryButton(new JButton(cancelText));
            cancel.addActionListener(e -> dialog.dispose());
            buttons.add(cancel);
        }
        JButton ok = new JButton(okText);
        if (danger) UiTheme.styleDangerButton(ok); else UiTheme.stylePrimaryButton(ok);
        ok.addActionListener(e -> { accepted[0] = true; dialog.dispose(); });
        buttons.add(ok);

        JPanel content = new JPanel(new BorderLayout(0, UiTheme.SP_2));
        content.setBackground(Color.WHITE);
        content.setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_3, UiTheme.SP_3, UiTheme.SP_2 + 4, UiTheme.SP_3));
        content.add(head, BorderLayout.NORTH);
        JPanel bodyHost = new JPanel(new BorderLayout());
        bodyHost.setOpaque(false);
        bodyHost.setBorder(BorderFactory.createEmptyBorder(0, icon == null ? 0 : 48, 0, 0));
        bodyHost.add(body, BorderLayout.CENTER);
        content.add(bodyHost, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(ok);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setResizable(false);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return accepted[0];
    }
}
