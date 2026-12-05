package vn.quanlythuctap.client.ui;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.plaf.basic.BasicButtonUI;

/** Three button kinds (primary / secondary / danger) with hover, pressed and hand cursor. */
public class ModernButton extends JButton {
    public enum Kind { PRIMARY, SECONDARY, DANGER }

    public ModernButton(String text, Kind kind) {
        super(text);
        install(this, kind);
    }

    /** Applies the modern look to an existing button without changing its identity or listeners. */
    public static JButton install(JButton button, Kind kind) {
        button.setUI(new ModernButtonUI(kind));
        return button;
    }

    private static final class ModernButtonUI extends BasicButtonUI {
        private final Kind kind;

        ModernButtonUI(Kind kind) { this.kind = kind; }

        @Override
        public void installUI(JComponent c) {
            super.installUI(c);
            AbstractButton b = (AbstractButton) c;
            b.setOpaque(false);
            b.setContentAreaFilled(false);
            b.setFocusPainted(false);
            b.setRolloverEnabled(true);
            b.setFont(UiTheme.FONT_BOLD);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setBorder(BorderFactory.createEmptyBorder(9, 18, 9, 18));
            b.setForeground(textColor(true));
        }

        private Color textColor(boolean enabled) {
            if (!enabled) return UiTheme.TEXT_MUTED;
            return kind == Kind.SECONDARY ? UiTheme.TEXT_PRIMARY : Color.WHITE;
        }

        private Color background(ButtonModel m, boolean enabled) {
            if (!enabled) return new Color(241, 245, 249);
            switch (kind) {
                case DANGER:
                    return m.isPressed() ? UiTheme.DANGER_PRESSED : m.isRollover() ? UiTheme.DANGER_HOVER : UiTheme.DANGER;
                case SECONDARY:
                    return m.isPressed() ? new Color(226, 232, 240) : m.isRollover() ? new Color(248, 250, 252) : Color.WHITE;
                default:
                    return m.isPressed() ? UiTheme.PRIMARY_PRESSED : m.isRollover() ? UiTheme.PRIMARY_HOVER : UiTheme.PRIMARY;
            }
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            AbstractButton b = (AbstractButton) c;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(background(b.getModel(), b.isEnabled()));
            g2.fillRoundRect(0, 0, c.getWidth(), c.getHeight(), UiTheme.RADIUS_CONTROL * 2, UiTheme.RADIUS_CONTROL * 2);
            if (kind == Kind.SECONDARY || !b.isEnabled()) {
                g2.setColor(UiTheme.BORDER_INPUT);
                g2.drawRoundRect(0, 0, c.getWidth() - 1, c.getHeight() - 1,
                        UiTheme.RADIUS_CONTROL * 2, UiTheme.RADIUS_CONTROL * 2);
            }
            g2.dispose();
            ((Graphics2D) g).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            super.paint(g, c);
        }

        @Override
        protected void paintText(Graphics g, JComponent c, Rectangle textRect, String text) {
            AbstractButton b = (AbstractButton) c;
            g.setFont(b.getFont());
            g.setColor(b.isEnabled() ? b.getForeground() : textColor(false));
            g.drawString(text, textRect.x, textRect.y + g.getFontMetrics().getAscent());
        }
    }
}
