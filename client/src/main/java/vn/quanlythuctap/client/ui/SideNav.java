package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Dark left navigation: brand block, nav items (selected one highlighted) and a footer slot. */
public class SideNav extends JPanel {
    private final List<NavButton> buttons = new ArrayList<>();
    private final JPanel footer = new JPanel();
    private final Consumer<String> onSelect;

    public SideNav(String brand, String subtitle, List<String> items, Consumer<String> onSelect) {
        super(new BorderLayout());
        this.onSelect = onSelect;
        setBackground(UiTheme.BG_HEADER);
        setPreferredSize(new Dimension(232, 0));

        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_3, UiTheme.SP_2 + 4, UiTheme.SP_3, UiTheme.SP_2));
        top.add(new JLabel(Icons.logo(36)), BorderLayout.WEST);
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new BoxLayout(names, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(brand);
        title.setFont(UiTheme.FONT_SUBTITLE);
        title.setForeground(Color.WHITE);
        JLabel sub = new JLabel(subtitle);
        sub.setFont(UiTheme.FONT_SMALL);
        sub.setForeground(new Color(148, 163, 184));
        names.add(title);
        names.add(sub);
        top.add(names, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_1, UiTheme.SP_1 + 4, UiTheme.SP_1, UiTheme.SP_1 + 4));
        for (String item : items) {
            NavButton b = new NavButton(item);
            b.setAlignmentX(LEFT_ALIGNMENT);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            b.addActionListener(e -> select(item, true));
            buttons.add(b);
            list.add(b);
            list.add(Box.createVerticalStrut(4));
        }
        add(list, BorderLayout.CENTER);

        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_1, UiTheme.SP_2, UiTheme.SP_2, UiTheme.SP_2));
        add(footer, BorderLayout.SOUTH);
    }

    public void addFooter(JComponent component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        footer.add(component);
    }

    public void select(String item, boolean fire) {
        for (NavButton b : buttons) b.setSelected(b.getText().equals(item));
        repaint();
        if (fire) onSelect.accept(item);
    }

    private static final class NavButton extends JButton {
        private boolean hover;

        NavButton(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setHorizontalAlignment(LEFT);
            setFont(UiTheme.FONT_BOLD);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 12));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (isSelected()) {
                g2.setColor(new Color(255, 255, 255, 28));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g2.setColor(UiTheme.PRIMARY);
                g2.fillRoundRect(0, 8, 4, getHeight() - 16, 4, 4);
            } else if (hover) {
                g2.setColor(new Color(255, 255, 255, 14));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            }
            g2.setFont(getFont());
            g2.setColor(isSelected() ? Color.WHITE : new Color(203, 213, 225));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            g2.drawString(getText(), 16, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }
}
