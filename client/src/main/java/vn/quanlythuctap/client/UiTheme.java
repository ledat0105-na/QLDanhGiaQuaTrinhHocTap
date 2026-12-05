package vn.quanlythuctap.client;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.text.JTextComponent;

/**
 * Unified modern design system for all Swing Client windows.
 * Pure JDK Swing (zero external dependencies), keeping component identities and behavior intact.
 */
final class UiTheme {
    static final Color BG_APP = new Color(244, 246, 250);
    static final Color BG_CARD = Color.WHITE;
    static final Color BG_HEADER = new Color(15, 23, 42);
    static final Color BG_SUBHEADER = new Color(241, 245, 249);
    static final Color PRIMARY = new Color(37, 99, 235);
    static final Color PRIMARY_HOVER = new Color(29, 78, 216);
    static final Color SUCCESS = new Color(5, 150, 105);
    static final Color DANGER = new Color(220, 38, 38);
    static final Color WARNING = new Color(217, 119, 6);
    static final Color TEXT_PRIMARY = new Color(15, 23, 42);
    static final Color TEXT_SECONDARY = new Color(71, 85, 105);
    static final Color BORDER = new Color(226, 232, 240);
    static final Color BORDER_INPUT = new Color(203, 213, 225);
    static final Color ROW_ALT = new Color(248, 250, 252);
    static final Color ROW_SELECT = new Color(219, 234, 254);

    static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 20);
    static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.BOLD, 14);
    static final Font FONT_BODY = new Font("Segoe UI", Font.PLAIN, 13);
    static final Font FONT_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    static final Font FONT_SMALL = new Font("Segoe UI", Font.PLAIN, 12);

    private static volatile boolean defaultsInstalled = false;

    private UiTheme() {}

    static void installGlobalDefaults() {
        if (defaultsInstalled) return;
        defaultsInstalled = true;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {}
        UIManager.put("defaultFont", FONT_BODY);
        UIManager.put("Label.font", FONT_BODY);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("Button.font", FONT_BOLD);
        UIManager.put("TextField.font", FONT_BODY);
        UIManager.put("PasswordField.font", FONT_BODY);
        UIManager.put("TextArea.font", FONT_BODY);
        UIManager.put("ComboBox.font", FONT_BODY);
        UIManager.put("Table.font", FONT_BODY);
        UIManager.put("TableHeader.font", FONT_BOLD);
        UIManager.put("TabbedPane.font", FONT_BOLD);
        UIManager.put("Panel.background", BG_APP);
        UIManager.put("TabbedPane.background", BG_APP);
        UIManager.put("TabbedPane.contentAreaColor", BG_APP);
        UIManager.put("OptionPane.background", BG_CARD);
        UIManager.put("OptionPane.messageFont", FONT_BODY);
        UIManager.put("ToolTip.background", BG_HEADER);
        UIManager.put("ToolTip.foreground", Color.WHITE);
        UIManager.put("ToolTip.font", FONT_SMALL);
    }

    static JButton stylePrimaryButton(JButton b) {
        return styleButton(b, PRIMARY, Color.WHITE, PRIMARY);
    }

    static JButton styleSuccessButton(JButton b) {
        return styleButton(b, SUCCESS, Color.WHITE, SUCCESS);
    }

    static JButton styleDangerButton(JButton b) {
        return styleButton(b, DANGER, Color.WHITE, DANGER);
    }

    static JButton styleSecondaryButton(JButton b) {
        return styleButton(b, BG_CARD, TEXT_PRIMARY, BORDER_INPUT);
    }

    private static JButton styleButton(JButton b, Color bg, Color fg, Color borderColor) {
        b.setFont(FONT_BOLD);
        b.setBackground(bg);
        b.setForeground(fg);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(borderColor, 1, true),
                BorderFactory.createEmptyBorder(6, 14, 6, 14)
        ));
        return b;
    }

    static void styleInput(JTextComponent field) {
        field.setFont(FONT_BODY);
        field.setForeground(TEXT_PRIMARY);
        field.setBackground(BG_CARD);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_INPUT, 1, true),
                BorderFactory.createEmptyBorder(6, 10, 6, 10)
        ));
    }

    static void styleCombo(JComboBox<?> combo) {
        combo.setFont(FONT_BODY);
        combo.setBackground(BG_CARD);
        combo.setForeground(TEXT_PRIMARY);
        combo.setPreferredSize(new Dimension(Math.max(140, combo.getPreferredSize().width), 32));
    }

    static JPanel styleCard(JPanel panel) {
        panel.setBackground(BG_CARD);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)
        ));
        return panel;
    }

    static Border cardBorder(String title) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        BorderFactory.createLineBorder(BORDER, 1, true),
                        " " + title + " ",
                        javax.swing.border.TitledBorder.LEFT,
                        javax.swing.border.TitledBorder.TOP,
                        FONT_SUBTITLE,
                        TEXT_PRIMARY
                ),
                BorderFactory.createEmptyBorder(6, 8, 8, 8)
        );
    }

    static void styleScroll(JScrollPane scroll) {
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1, true));
    }

    static void styleTable(JTable table, int... statusColumns) {
        table.setFont(FONT_BODY);
        table.setRowHeight(32);
        table.setShowHorizontalLines(true);
        table.setShowVerticalLines(false);
        table.setGridColor(BORDER);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setBackground(BG_CARD);
        table.setForeground(TEXT_PRIMARY);
        table.setSelectionBackground(ROW_SELECT);
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        if (header != null) {
            header.setFont(FONT_BOLD);
            header.setBackground(BG_SUBHEADER);
            header.setForeground(TEXT_SECONDARY);
            header.setPreferredSize(new Dimension(header.getPreferredSize().width, 36));
            header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        }

        Set<Integer> statusSet = new java.util.HashSet<>();
        for (int c : statusColumns) statusSet.add(c);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tbl, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                JLabel lbl = (JLabel) super.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, column);
                lbl.setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
                int modelCol = tbl.convertColumnIndexToModel(column);
                String text = value == null ? "" : value.toString().trim();

                if (isSelected) {
                    lbl.setBackground(ROW_SELECT);
                    lbl.setForeground(TEXT_PRIMARY);
                } else {
                    lbl.setBackground(row % 2 == 0 ? BG_CARD : ROW_ALT);
                    lbl.setForeground(TEXT_PRIMARY);
                }

                if (statusSet.contains(modelCol) && !text.isEmpty()) {
                    lbl.setFont(FONT_BOLD);
                    lbl.setHorizontalAlignment(SwingConstants.CENTER);
                    Color badgeBg = badgeBackground(text);
                    Color badgeFg = badgeForeground(text);
                    if (badgeBg != null && !isSelected) {
                        lbl.setBackground(badgeBg);
                        lbl.setForeground(badgeFg);
                    } else if (badgeFg != null) {
                        lbl.setForeground(badgeFg);
                    }
                } else {
                    lbl.setFont(FONT_BODY);
                    lbl.setHorizontalAlignment(SwingConstants.LEFT);
                }
                return lbl;
            }
        };
        table.setDefaultRenderer(Object.class, cellRenderer);
        table.setDefaultRenderer(Number.class, cellRenderer);
    }

    private static Color badgeBackground(String text) {
        String u = text.toUpperCase();
        if (u.contains("KHONG_DAT") || u.contains("TU_CHOI") || u.contains("HUY") || u.contains("KHÔNG ĐẠT") || u.contains("TỪ CHỐI")) {
            return new Color(254, 226, 226);
        }
        if (u.equals("DAT") || u.contains("DA_PHE_DUYET") || u.contains("DA_XAC_MINH") || u.contains("DA_GHI_NHAN")
                || u.contains("MO_DANG_KY") || u.contains("HOAN_THANH") || u.contains("ĐẠT") || u.contains("ĐÃ ")) {
            return new Color(209, 250, 229);
        }
        if (u.contains("CHO_") || u.contains("CAN_") || u.contains("DANG_") || u.contains("CHỜ") || u.contains("ĐANG")) {
            return new Color(254, 243, 199);
        }
        if (u.contains("CHUA_") || u.contains("NHAP")) {
            return new Color(241, 245, 249);
        }
        return null;
    }

    private static Color badgeForeground(String text) {
        String u = text.toUpperCase();
        if (u.contains("KHONG_DAT") || u.contains("TU_CHOI") || u.contains("HUY") || u.contains("KHÔNG ĐẠT") || u.contains("TỪ CHỐI")) {
            return new Color(185, 28, 28);
        }
        if (u.equals("DAT") || u.contains("DA_PHE_DUYET") || u.contains("DA_XAC_MINH") || u.contains("DA_GHI_NHAN")
                || u.contains("MO_DANG_KY") || u.contains("HOAN_THANH") || u.contains("ĐẠT") || u.contains("ĐÃ ")) {
            return new Color(4, 120, 87);
        }
        if (u.contains("CHO_") || u.contains("CAN_") || u.contains("DANG_") || u.contains("CHỜ") || u.contains("ĐANG")) {
            return new Color(180, 83, 9);
        }
        if (u.contains("CHUA_") || u.contains("NHAP")) {
            return TEXT_SECONDARY;
        }
        return null;
    }

    /** Subtle rounded pill label for role/connection badges. */
    static JLabel pillLabel(String text, Color bg, Color fg) {
        JLabel l = new JLabel(text) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        l.setOpaque(false);
        l.setBackground(bg);
        l.setForeground(fg);
        l.setFont(FONT_BOLD);
        l.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        return l;
    }
}
