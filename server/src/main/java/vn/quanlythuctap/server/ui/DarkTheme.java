package vn.quanlythuctap.server.ui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.border.Border;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;

/**
 * Consistent modern Dark Dashboard theme tokens and component stylers for Server Control Center.
 */
public final class DarkTheme {
    public static final Color BG_APP = new Color(15, 23, 42);         // #0F172A
    public static final Color BG_SIDEBAR = new Color(17, 24, 39);     // #111827
    public static final Color BG_CARD = new Color(30, 41, 59);        // #1E293B
    public static final Color BG_SURFACE = new Color(51, 65, 85);     // #334155
    public static final Color BG_TABLE_ALT = new Color(24, 34, 52);
    public static final Color BORDER = new Color(51, 65, 85);
    public static final Color TEXT_PRIMARY = new Color(248, 250, 252);
    public static final Color TEXT_MUTED = new Color(148, 163, 184);
    public static final Color ACCENT = new Color(56, 189, 248);       // #38BDF8
    public static final Color SUCCESS = new Color(34, 197, 94);       // #22C55E
    public static final Color WARNING = new Color(245, 158, 11);      // #F59E0B
    public static final Color DANGER = new Color(239, 68, 68);        // #EF4444

    public static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 18);
    public static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.BOLD, 13);
    public static final Font FONT_BODY = new Font("Segoe UI", Font.PLAIN, 13);
    public static final Font FONT_MONO = new Font("Consolas", Font.PLAIN, 12);
    public static final Font FONT_METRIC = new Font("Segoe UI", Font.BOLD, 24);

    private DarkTheme() {}

    public static Border cardBorder() {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1),
                BorderFactory.createEmptyBorder(14, 16, 14, 16)
        );
    }

    public static JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(BG_CARD);
        p.setBorder(cardBorder());
        return p;
    }

    public static JLabel label(String text, Font font, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    public static JButton button(String text, Color bg) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setForeground(TEXT_PRIMARY);
        b.setBackground(bg);
        b.setOpaque(true);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(bg.equals(DANGER) ? DANGER : BORDER, 1, true),
                BorderFactory.createEmptyBorder(8, 15, 8, 15)
        ));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    public static void styleField(JTextField field) {
        field.setBackground(BG_APP);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(TEXT_PRIMARY);
        field.setFont(FONT_BODY);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                BorderFactory.createEmptyBorder(7, 10, 7, 10)
        ));
    }

    public static void styleCombo(JComboBox<?> combo) {
        combo.setBackground(BG_APP);
        combo.setForeground(TEXT_PRIMARY);
        combo.setFont(FONT_BODY);
        combo.setPreferredSize(new java.awt.Dimension(Math.max(120, combo.getPreferredSize().width), 34));
    }

    public static void styleTable(JTable table) {
        table.setBackground(BG_CARD);
        table.setForeground(TEXT_PRIMARY);
        table.setFont(FONT_BODY);
        table.setRowHeight(36);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new java.awt.Dimension(0, 1));
        table.setSelectionBackground(new Color(14, 116, 144));
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setBackground(BG_APP);
        header.setForeground(TEXT_MUTED);
        header.setFont(new Font("Segoe UI", Font.BOLD, 11));
        header.setPreferredSize(new java.awt.Dimension(header.getPreferredSize().width, 36));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? BG_CARD : BG_TABLE_ALT);
                    c.setForeground(TEXT_PRIMARY);
                }
                if (c instanceof JComponent jc) {
                    jc.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                }
                String text = value == null ? "" : value.toString();
                if (!isSelected) {
                    if ("ONLINE".equals(text) || "OK".equals(text) || "COMMITTED".equals(text) || "RESOLVED".equals(text)) {
                        c.setForeground(SUCCESS);
                    } else if ("WARNING".equals(text) || "SLOW".equals(text) || "IN_TX".equals(text) || "KICKED".equals(text)) {
                        c.setForeground(WARNING);
                    } else if ("ERROR".equals(text) || "CRITICAL".equals(text) || "FAILED".equals(text) || "ROLLED_BACK".equals(text)) {
                        c.setForeground(DANGER);
                    } else if ("OFFLINE".equals(text)) {
                        c.setForeground(TEXT_MUTED);
                    }
                }
                return c;
            }
        });
    }

    public static JScrollPane darkScroll(Component view) {
        JScrollPane sp = new JScrollPane(view);
        sp.getViewport().setBackground(BG_CARD);
        sp.setBorder(BorderFactory.createLineBorder(BORDER));
        return sp;
    }
}
