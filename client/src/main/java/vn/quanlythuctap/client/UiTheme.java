package vn.quanlythuctap.client;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.text.JTextComponent;

/** Bảng màu và kiểu dáng hiện đại dùng chung cho toàn bộ giao diện Swing Desktop. */
final class UiTheme {
    static final Color BG_APP = new Color(0xF3F6FA);
    static final Color BG_SURFACE = Color.WHITE;
    static final Color BG_HEADER = new Color(0x0F294A);
    static final Color BG_HEADER_SUB = new Color(0x183A66);
    static final Color BG_TABLE_HEADER = new Color(0xEDF2F7);
    static final Color ROW_ALT = new Color(0xF8FAFC);
    static final Color ROW_SELECT = new Color(0xDBEAFE);

    static final Color PRIMARY = new Color(0x1D4ED8);
    static final Color PRIMARY_HOVER = new Color(0x1E40AF);
    static final Color SUCCESS = new Color(0x059669);
    static final Color SUCCESS_HOVER = new Color(0x047857);
    static final Color DANGER = new Color(0xDC2626);
    static final Color DANGER_HOVER = new Color(0xB91C1C);

    static final Color TEXT_PRIMARY = new Color(0x0F172A);
    static final Color TEXT_MUTED = new Color(0x475569);
    static final Color BORDER = new Color(0xD5DFEC);
    static final Color BORDER_FOCUS = new Color(0x60A5FA);

    static final Font FONT_BASE = new Font("Segoe UI", Font.PLAIN, 13);
    static final Font FONT_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 20);
    static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.PLAIN, 12);

    private static final AtomicBoolean INSTALLED = new AtomicBoolean();

    private UiTheme() {}

    static void install() {
        if (!INSTALLED.compareAndSet(false, true)) return;
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {}

        UIManager.put("Panel.background", BG_APP);
        UIManager.put("OptionPane.background", BG_SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT_PRIMARY);
        UIManager.put("Label.font", FONT_BASE);
        UIManager.put("Label.foreground", TEXT_PRIMARY);
        UIManager.put("Button.font", FONT_BASE);
        UIManager.put("ToggleButton.font", FONT_BASE);
        UIManager.put("TextField.font", FONT_BASE);
        UIManager.put("PasswordField.font", FONT_BASE);
        UIManager.put("TextArea.font", FONT_BASE);
        UIManager.put("ComboBox.font", FONT_BASE);
        UIManager.put("ComboBox.background", BG_SURFACE);
        UIManager.put("TabbedPane.font", FONT_BOLD);
        UIManager.put("TabbedPane.background", BG_APP);
        UIManager.put("TabbedPane.foreground", TEXT_PRIMARY);
        UIManager.put("Table.font", FONT_BASE);
        UIManager.put("Table.foreground", TEXT_PRIMARY);
        UIManager.put("Table.background", BG_SURFACE);
        UIManager.put("Table.selectionBackground", ROW_SELECT);
        UIManager.put("Table.selectionForeground", TEXT_PRIMARY);
        UIManager.put("Table.gridColor", new Color(0xE2E8F0));
        UIManager.put("TableHeader.font", FONT_BOLD);
        UIManager.put("TableHeader.background", BG_TABLE_HEADER);
        UIManager.put("TableHeader.foreground", TEXT_PRIMARY);
        UIManager.put("TitledBorder.font", FONT_BOLD);
        UIManager.put("TitledBorder.titleColor", BG_HEADER);
        UIManager.put("ScrollPane.background", BG_SURFACE);
        UIManager.put("Viewport.background", BG_SURFACE);
        UIManager.put("ToolTip.font", FONT_SUBTITLE);
        UIManager.put("ToolTip.background", BG_HEADER);
        UIManager.put("ToolTip.foreground", Color.WHITE);
    }

    static void styleSolidButton(AbstractButton b, Color bg, Color hover, Color fg) {
        b.setFont(FONT_BOLD);
        b.setForeground(fg);
        b.setBackground(bg);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(new EmptyBorder(7, 15, 7, 15));
        b.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) { if (b.isEnabled()) b.setBackground(hover); }
            @Override public void mouseExited(MouseEvent e) { b.setBackground(bg); }
        });
    }

    static void stylePrimaryButton(AbstractButton b) {
        styleSolidButton(b, PRIMARY, PRIMARY_HOVER, Color.WHITE);
    }

    static void styleSuccessButton(AbstractButton b) {
        styleSolidButton(b, SUCCESS, SUCCESS_HOVER, Color.WHITE);
    }

    static void styleDangerButton(AbstractButton b) {
        styleSolidButton(b, DANGER, DANGER_HOVER, Color.WHITE);
    }

    static void styleHeaderActionButton(AbstractButton b) {
        styleSolidButton(b, new Color(0x2563EB), new Color(0x1D4ED8), Color.WHITE);
    }

    static void styleNavButton(AbstractButton b) {
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setForeground(TEXT_PRIMARY);
        b.setBackground(BG_SURFACE);
        b.setOpaque(true);
        b.setContentAreaFilled(true);
        b.setFocusPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        Border normalBorder = new CompoundBorder(new LineBorder(BORDER, 1, true), new EmptyBorder(6, 12, 6, 12));
        Border hoverBorder = new CompoundBorder(new LineBorder(BORDER_FOCUS, 1, true), new EmptyBorder(6, 12, 6, 12));
        b.setBorder(normalBorder);
        b.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (b.isEnabled()) {
                    b.setBackground(new Color(0xEFF6FF));
                    b.setForeground(PRIMARY);
                    b.setBorder(hoverBorder);
                }
            }
            @Override public void mouseExited(MouseEvent e) {
                b.setBackground(BG_SURFACE);
                b.setForeground(TEXT_PRIMARY);
                b.setBorder(normalBorder);
            }
        });
    }

    static void styleSecondaryButton(AbstractButton b) {
        styleNavButton(b);
        b.setFont(FONT_BASE);
    }

    static void styleInput(JTextComponent field) {
        field.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        field.setForeground(TEXT_PRIMARY);
        field.setBackground(BG_SURFACE);
        field.setBorder(new CompoundBorder(new LineBorder(new Color(0xCBD5E1), 1, true), new EmptyBorder(7, 10, 7, 10)));
    }

    static JScrollPane wrapTable(JTable table) {
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(new LineBorder(BORDER, 1));
        scroll.getViewport().setBackground(BG_SURFACE);
        return scroll;
    }

    static void styleTable(JTable table, int statusColumn) {
        table.setRowHeight(32);
        table.setFont(FONT_BASE);
        table.setForeground(TEXT_PRIMARY);
        table.setBackground(BG_SURFACE);
        table.setSelectionBackground(ROW_SELECT);
        table.setSelectionForeground(TEXT_PRIMARY);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(new Color(0xE2E8F0));
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();
        header.setFont(FONT_BOLD);
        header.setBackground(BG_TABLE_HEADER);
        header.setForeground(BG_HEADER);
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 35));
        header.setReorderingAllowed(false);

        DefaultTableCellRenderer cellRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected,
                                                           boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(t, value, isSelected, hasFocus, row, column);
                setBorder(new EmptyBorder(0, 10, 0, 10));
                if (!isSelected) {
                    c.setBackground(row % 2 == 0 ? BG_SURFACE : ROW_ALT);
                    c.setForeground(TEXT_PRIMARY);
                }
                if (column == statusColumn && value != null) {
                    applyStatusStyle(this, value.toString(), isSelected);
                } else {
                    setFont(FONT_BASE);
                }
                return c;
            }
        };

        for (int i = 0; i < table.getColumnCount(); i++) {
            Class<?> cls = table.getColumnClass(i);
            if (cls != Boolean.class) {
                table.getColumnModel().getColumn(i).setCellRenderer(cellRenderer);
            }
        }
    }

    private static void applyStatusStyle(JLabel label, String raw, boolean selected) {
        String s = raw.toUpperCase();
        label.setFont(FONT_BOLD);
        if (selected) return;
        if (s.contains("DA_GHI_NHAN") || s.contains("DA_CONG_NHAN") || s.contains("HOAN_THANH")
                || s.contains("ĐANG MỞ ĐĂNG KÝ") || s.equals("DAT") || s.contains("ĐẠT")) {
            label.setBackground(new Color(0xDCFCE7));
            label.setForeground(new Color(0x166534));
        } else if (s.contains("DANG_THUC_TAP") || s.contains("CHO_TIEP_NHAN") || s.contains("DA_TIEP_NHAN")
                || s.contains("ĐÃ ĐƯỢC DUYỆT") || s.contains("DA_PHE_DUYET")) {
            label.setBackground(new Color(0xDBEAFE));
            label.setForeground(new Color(0x1E40AF));
        } else if (s.contains("CHO_") || s.contains("CHỜ") || s.contains("NHAP") || s.contains("NHÁP") || s.contains("BO_SUNG")) {
            label.setBackground(new Color(0xFEF3C7));
            label.setForeground(new Color(0x92400E));
        } else if (s.contains("TU_CHOI") || s.contains("TỪ CHỐI") || s.contains("KHONG_") || s.contains("HỦY") || s.contains("HUY")) {
            label.setBackground(new Color(0xFEE2E2));
            label.setForeground(new Color(0x991B1B));
        }
    }

    /** FlowLayout tự tính đúng chiều cao khi các nút xuống dòng, tránh cắt mất nút ở hàng dưới. */
    static final class WrapLayout extends FlowLayout {
        WrapLayout(int align, int hgap, int vgap) {
            super(align, hgap, vgap);
        }

        @Override
        public Dimension preferredLayoutSize(Container target) {
            return layoutSize(target, true);
        }

        @Override
        public Dimension minimumLayoutSize(Container target) {
            Dimension min = layoutSize(target, false);
            min.width -= (getHgap() + 1);
            return min;
        }

        private Dimension layoutSize(Container target, boolean preferred) {
            synchronized (target.getTreeLock()) {
                int targetWidth = target.getSize().width;
                Container container = target;
                while (targetWidth == 0 && container.getParent() != null) {
                    container = container.getParent();
                    targetWidth = container.getSize().width;
                }
                if (targetWidth <= 0) targetWidth = 1080;

                int hgap = getHgap();
                int vgap = getVgap();
                Insets insets = target.getInsets();
                int maxWidth = targetWidth - (insets.left + insets.right + hgap * 2);

                Dimension dim = new Dimension(0, 0);
                int rowWidth = 0;
                int rowHeight = 0;
                int nmembers = target.getComponentCount();
                for (int i = 0; i < nmembers; i++) {
                    Component m = target.getComponent(i);
                    if (!m.isVisible()) continue;
                    Dimension d = preferred ? m.getPreferredSize() : m.getMinimumSize();
                    if (rowWidth > 0 && rowWidth + d.width > maxWidth) {
                        dim.width = Math.max(dim.width, rowWidth);
                        if (dim.height > 0) dim.height += vgap;
                        dim.height += rowHeight;
                        rowWidth = 0;
                        rowHeight = 0;
                    }
                    if (rowWidth != 0) rowWidth += hgap;
                    rowWidth += d.width;
                    rowHeight = Math.max(rowHeight, d.height);
                }
                dim.width = Math.max(dim.width, rowWidth);
                if (dim.height > 0) dim.height += vgap;
                dim.height += rowHeight;
                dim.width += insets.left + insets.right + hgap * 2;
                dim.height += insets.top + insets.bottom + vgap * 2;
                return dim;
            }
        }
    }
}
