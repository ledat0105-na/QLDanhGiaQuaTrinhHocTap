package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/** Replaces the raw JOptionPane with a titled dialog that uses the standard button kinds. */
public final class UiDialog {
    public record NotificationItem(String title, String message, String time, boolean read) {}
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

    /** Shows a modern card list of handoff notifications instead of plain text. */
    public static void notifications(Component parent, String title, List<NotificationItem> items) {
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBackground(UiTheme.BG_APP);
        list.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        if (items == null || items.isEmpty()) {
            RoundedPanel empty = new RoundedPanel(new BorderLayout(0, 8), UiTheme.SP_3);
            JLabel icon = new JLabel(Icons.info(32, UiTheme.TEXT_MUTED), JLabel.CENTER);
            JLabel lbl = new JLabel("Hiện chưa có thông báo nào.", JLabel.CENTER);
            lbl.setFont(UiTheme.FONT_BODY);
            lbl.setForeground(UiTheme.TEXT_MUTED);
            empty.add(icon, BorderLayout.CENTER);
            empty.add(lbl, BorderLayout.SOUTH);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            list.add(empty);
        } else {
            for (NotificationItem item : items) {
                RoundedPanel card = new RoundedPanel(new BorderLayout(0, 6), UiTheme.SP_2);
                if (!item.read()) card.fill(new Color(239, 246, 255));
                JPanel top = new JPanel(new BorderLayout(8, 0));
                top.setOpaque(false);
                JLabel t = new JLabel("<html><body style='width:340px'>" + escape(item.title()) + "</body></html>");
                t.setFont(UiTheme.FONT_BOLD);
                t.setForeground(UiTheme.TEXT_PRIMARY);
                PillBadge badge = new PillBadge(item.read() ? "Đã đọc" : "MỚI",
                        item.read() ? UiTheme.Tone.NEUTRAL : UiTheme.Tone.WARNING);
                top.add(t, BorderLayout.CENTER);
                top.add(badge, BorderLayout.EAST);

                JLabel msg = new JLabel("<html><body style='width:410px'>" + escape(item.message()) + "</body></html>");
                msg.setFont(UiTheme.FONT_BODY);
                msg.setForeground(UiTheme.TEXT_SECONDARY);

                JPanel bottom = new JPanel(new BorderLayout());
                bottom.setOpaque(false);
                if (item.time() != null && !item.time().isBlank()) {
                    JLabel time = UiTheme.caption(item.time());
                    bottom.add(time, BorderLayout.EAST);
                }

                card.add(top, BorderLayout.NORTH);
                card.add(msg, BorderLayout.CENTER);
                card.add(bottom, BorderLayout.SOUTH);
                card.setAlignmentX(Component.LEFT_ALIGNMENT);
                card.setMaximumSize(new Dimension(500, 140));
                list.add(card);
                list.add(Box.createVerticalStrut(8));
            }
        }
        JScrollPane scroll = new JScrollPane(list);
        UiTheme.styleScroll(scroll);
        scroll.setPreferredSize(new Dimension(520, Math.min(420, Math.max(150, (items == null ? 1 : items.size()) * 115))));
        show(parent, title, Icons.info(28, UiTheme.PRIMARY), scroll, "Đóng", null, false);
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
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
