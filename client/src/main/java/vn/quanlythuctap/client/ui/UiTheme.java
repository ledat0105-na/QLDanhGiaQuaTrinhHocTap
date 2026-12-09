package vn.quanlythuctap.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.text.JTextComponent;

/**
 * The single source of truth for colours, fonts, radii and spacing of every Swing window.
 * Pure JDK Swing, no external dependency. All other UI classes read from here.
 */
public final class UiTheme {
    private UiTheme() {}

    // ------------------------------------------------------------------ colours
    public static final Color BG_APP = new Color(244, 247, 250);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BG_HEADER = new Color(20, 48, 73);
    public static final Color BG_SUBHEADER = new Color(247, 249, 252);
    public static final Color BRAND_RED = new Color(177, 39, 31);
    public static final Color ACCENT_GOLD = new Color(235, 183, 112);
    public static final Color PRIMARY = BRAND_RED;
    public static final Color PRIMARY_HOVER = new Color(148, 31, 26);
    public static final Color PRIMARY_PRESSED = new Color(119, 24, 21);
    public static final Color PRIMARY_SOFT = new Color(252, 239, 237);
    public static final Color SUCCESS = new Color(22, 163, 74);
    public static final Color WARNING = new Color(217, 119, 6);
    public static final Color DANGER = new Color(220, 38, 38);
    public static final Color DANGER_HOVER = new Color(185, 28, 28);
    public static final Color DANGER_PRESSED = new Color(153, 27, 27);
    public static final Color TEXT_PRIMARY = new Color(15, 23, 42);
    public static final Color TEXT_SECONDARY = new Color(71, 85, 105);
    public static final Color TEXT_MUTED = new Color(100, 116, 139);
    public static final Color BORDER = new Color(226, 232, 240);
    public static final Color BORDER_INPUT = new Color(203, 213, 225);
    public static final Color ROW_ALT = new Color(250, 251, 253);
    public static final Color ROW_SELECT = new Color(250, 239, 237);

    // ------------------------------------------------------------------ geometry (8px grid)
    public static final int SP_1 = 8;
    public static final int SP_2 = 16;
    public static final int SP_3 = 24;
    public static final int SP_4 = 32;
    public static final int RADIUS_CARD = 12;
    public static final int RADIUS_CONTROL = 8;
    public static final int ROW_HEIGHT = 40;

    // ------------------------------------------------------------------ fonts (one family)
    public static final String FAMILY = resolveFamily();
    public static final Font FONT_TITLE = new Font(FAMILY, Font.BOLD, 22);
    public static final Font FONT_SUBTITLE = new Font(FAMILY, Font.BOLD, 15);
    public static final Font FONT_BODY = new Font(FAMILY, Font.PLAIN, 13);
    public static final Font FONT_BOLD = new Font(FAMILY, Font.BOLD, 13);
    public static final Font FONT_SMALL = new Font(FAMILY, Font.PLAIN, 12);
    public static final Font FONT_CAPTION = new Font(FAMILY, Font.BOLD, 11);

    private static String resolveFamily() {
        Set<String> available = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String name : List.of("Inter", "Segoe UI", "Arial", "Dialog")) {
            if (available.contains(name)) return name;
        }
        return Font.DIALOG;
    }

    // ------------------------------------------------------------------ status tones
    /** Green = done, amber = waiting, red = problem, grey = draft, blue = in progress. */
    public enum Tone {
        SUCCESS(new Color(220, 252, 231), new Color(22, 101, 52)),
        WARNING(new Color(254, 243, 199), new Color(146, 64, 14)),
        DANGER(new Color(254, 226, 226), new Color(153, 27, 27)),
        NEUTRAL(new Color(241, 245, 249), new Color(71, 85, 105)),
        INFO(new Color(219, 234, 254), new Color(29, 78, 216));

        public final Color bg;
        public final Color fg;
        Tone(Color bg, Color fg) { this.bg = bg; this.fg = fg; }
    }

    /** Maps a raw status key or a Vietnamese label to a tone. */
    public static Tone toneOf(String text) {
        if (text == null) return Tone.NEUTRAL;
        String u = text.trim().toUpperCase();
        if (u.isEmpty()) return Tone.NEUTRAL;
        if (u.contains("KHONG") || u.contains("KHÔNG") || u.contains("TU_CHOI") || u.contains("TỪ CHỐI")
                || u.contains("HUY") || u.contains("HỦY") || u.contains("QUA_HAN") || u.contains("QUÁ HẠN")
                || u.contains("MẤT") || u.contains("LỖI") || u.contains("DA_DUNG") || u.contains("DỪNG")) return Tone.DANGER;
        if (u.startsWith("CHO_") || u.startsWith("CHỜ") || u.startsWith("CAN_") || u.startsWith("CẦN")
                || u.contains("KIEM_TRA") || u.contains("KIỂM TRA")) return Tone.WARNING;
        if (u.startsWith("CHUA") || u.startsWith("CHƯA") || u.startsWith("NHAP") || u.startsWith("NHÁP")
                || u.equals("-")) return Tone.NEUTRAL;
        if (u.equals("DAT") || u.equals("ĐẠT") || u.startsWith("DA_") || u.startsWith("ĐÃ") || u.contains("ĐÃ ")
                || u.contains("HOAN_THANH") || u.contains("HOÀN THÀNH") || u.contains("CONG_NHAN")
                || u.contains("MO_DANG_KY") || u.contains("HOAT_DONG")) return Tone.SUCCESS;
        if (u.startsWith("DANG_") || u.startsWith("ĐANG")) return Tone.INFO;
        return Tone.NEUTRAL;
    }

    // ------------------------------------------------------------------ global defaults
    private static volatile boolean installed;

    public static void installGlobalDefaults() {
        if (installed) return;
        installed = true;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // keep the default look and feel
        }
        for (String key : new String[]{"Label.font", "TextField.font", "PasswordField.font", "TextArea.font",
                "ComboBox.font", "Table.font", "List.font", "OptionPane.messageFont", "OptionPane.buttonFont"})
            UIManager.put(key, FONT_BODY);
        UIManager.put("Button.font", FONT_BOLD);
        UIManager.put("TableHeader.font", FONT_CAPTION);
        UIManager.put("TabbedPane.font", FONT_BOLD);
        UIManager.put("TitledBorder.font", FONT_SUBTITLE);
        UIManager.put("ToolTip.font", FONT_SMALL);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("Panel.background", BG_APP);
        UIManager.put("TabbedPane.background", BG_APP);
        UIManager.put("TabbedPane.contentAreaColor", BG_APP);
        UIManager.put("OptionPane.background", BG_CARD);
        UIManager.put("ToolTip.background", BG_HEADER);
        UIManager.put("ToolTip.foreground", Color.WHITE);
    }

    // ------------------------------------------------------------------ buttons
    public static JButton stylePrimaryButton(JButton b) { return ModernButton.install(b, ModernButton.Kind.PRIMARY); }
    public static JButton styleSecondaryButton(JButton b) { return ModernButton.install(b, ModernButton.Kind.SECONDARY); }
    public static JButton styleDangerButton(JButton b) { return ModernButton.install(b, ModernButton.Kind.DANGER); }

    // ------------------------------------------------------------------ inputs
    public static Border inputBorder(boolean focused) {
        return new RoundedBorder(focused ? PRIMARY : BORDER_INPUT, focused ? 2 : 1, RADIUS_CONTROL,
                new Insets(focused ? 6 : 7, focused ? 11 : 12, focused ? 6 : 7, focused ? 11 : 12));
    }

    public static <T extends JTextComponent> T styleInput(T field) {
        field.setFont(FONT_BODY);
        field.setForeground(TEXT_PRIMARY);
        field.setBackground(BG_CARD);
        field.setCaretColor(PRIMARY);
        field.setSelectionColor(new Color(191, 219, 254));
        field.setSelectedTextColor(TEXT_PRIMARY);
        if (field instanceof javax.swing.JTextArea) {
            field.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            return field;
        }
        field.setBorder(inputBorder(false));
        if (field.getClientProperty("ui.focus") == null) {
            field.putClientProperty("ui.focus", Boolean.TRUE);
            field.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { field.setBorder(inputBorder(true)); }
                @Override public void focusLost(FocusEvent e) { field.setBorder(inputBorder(false)); }
            });
        }
        return field;
    }

    public static <T> JComboBox<T> styleCombo(JComboBox<T> combo) {
        combo.setFont(FONT_BODY);
        combo.setBackground(BG_CARD);
        combo.setForeground(TEXT_PRIMARY);
        combo.setPreferredSize(new Dimension(Math.max(150, combo.getPreferredSize().width), 36));
        return combo;
    }

    // ------------------------------------------------------------------ containers
    /** Styles an existing panel as a white card with a rounded hairline border. */
    public static javax.swing.JPanel styleCard(javax.swing.JPanel panel) {
        panel.setBackground(BG_CARD);
        panel.setBorder(new RoundedBorder(BORDER, 1, RADIUS_CARD, new Insets(SP_2, SP_2, SP_2, SP_2)));
        return panel;
    }

    public static Border cardBorder(String title) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(
                        new RoundedBorder(BORDER, 1, RADIUS_CARD, new Insets(0, 0, 0, 0)),
                        " " + title + " ", javax.swing.border.TitledBorder.LEFT,
                        javax.swing.border.TitledBorder.TOP, FONT_SUBTITLE, TEXT_PRIMARY),
                BorderFactory.createEmptyBorder(SP_1, SP_1, SP_1, SP_1));
    }

    public static JScrollPane styleScroll(JScrollPane scroll) {
        scroll.getViewport().setBackground(BG_CARD);
        scroll.setBackground(BG_CARD);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        if (scroll.getViewport().getView() instanceof JTextComponent text && text.getClientProperty("ui.scroll") == null) {
            text.putClientProperty("ui.scroll", Boolean.TRUE);
            text.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { scroll.setBorder(BorderFactory.createLineBorder(PRIMARY, 2)); }
                @Override public void focusLost(FocusEvent e) { scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1)); }
            });
        }
        return scroll;
    }

    public static JLabel caption(String text) {
        JLabel l = new JLabel(text);
        l.setFont(FONT_SMALL);
        l.setForeground(TEXT_MUTED);
        return l;
    }

    // ------------------------------------------------------------------ tables
    /** Header text is small, upper case and grey; no vertical grid; badge chips for the given columns. */
    public static void styleTable(JTable table, int... badgeColumns) {
        table.setFont(FONT_BODY);
        table.setRowHeight(ROW_HEIGHT);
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
            header.setReorderingAllowed(false);
            header.setPreferredSize(new Dimension(header.getPreferredSize().width, 36));
            header.setDefaultRenderer(new HeaderRenderer());
        }
        Set<Integer> badges = new HashSet<>();
        for (int c : badgeColumns) badges.add(c);
        TableCellRenderer renderer = new RowRenderer(badges);
        table.setDefaultRenderer(Object.class, renderer);
        table.setDefaultRenderer(Number.class, renderer);
        table.setDefaultRenderer(String.class, renderer);
        table.setDefaultRenderer(Integer.class, renderer);
        table.setDefaultRenderer(Long.class, renderer);
    }

    private static final class HeaderRenderer implements TableCellRenderer {
        private final JLabel label = new JLabel();

        HeaderRenderer() {
            label.setOpaque(true);
            label.setBackground(BG_SUBHEADER);
            label.setForeground(TEXT_MUTED);
            label.setFont(FONT_CAPTION);
            label.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER),
                    BorderFactory.createEmptyBorder(0, 12, 0, 12)));
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            String text = value == null ? "" : value.toString().toUpperCase();
            RowSorter<?> sorter = table.getRowSorter();
            if (sorter != null && !sorter.getSortKeys().isEmpty()) {
                RowSorter.SortKey key = sorter.getSortKeys().get(0);
                if (key.getColumn() == table.convertColumnIndexToModel(column)) {
                    if (key.getSortOrder() == SortOrder.ASCENDING) text += "  \u25B2";
                    else if (key.getSortOrder() == SortOrder.DESCENDING) text += "  \u25BC";
                }
            }
            label.setText(text);
            return label;
        }
    }

    private static final class RowRenderer implements TableCellRenderer {
        private final Set<Integer> badges;
        private final JLabel text = new JLabel();
        private final javax.swing.JPanel badgeHost = new javax.swing.JPanel(new java.awt.GridBagLayout());
        private final PillBadge badge = new PillBadge("", Tone.NEUTRAL);

        RowRenderer(Set<Integer> badges) {
            this.badges = badges;
            text.setOpaque(true);
            text.setFont(FONT_BODY);
            text.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            badgeHost.setOpaque(true);
            badgeHost.setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
            java.awt.GridBagConstraints gc = new java.awt.GridBagConstraints();
            gc.anchor = java.awt.GridBagConstraints.WEST;
            gc.weightx = 1;
            badgeHost.add(badge, gc);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                       boolean focus, int row, int column) {
            Color bg = selected ? ROW_SELECT : (row % 2 == 0 ? BG_CARD : ROW_ALT);
            String str = value == null ? "" : value.toString();
            int modelColumn = table.convertColumnIndexToModel(column);
            if (badges.contains(modelColumn) && !str.isBlank()) {
                badge.setText(str);
                badge.setTone(toneOf(str));
                badgeHost.setBackground(bg);
                return badgeHost;
            }
            text.setText(str);
            text.setBackground(bg);
            text.setForeground(TEXT_PRIMARY);
            text.setHorizontalAlignment(value instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT);
            return text;
        }
    }

    /** Draws a thin separator stroke used by several components. */
    static BasicStroke stroke(float width) {
        return new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    /** Convenience: opaque-free wrapper panel. */
    public static void transparent(JComponent c) {
        c.setOpaque(false);
    }
}
