package vn.quanlythuctap.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.ImageIcon;
import javax.swing.Icon;

/** Icons drawn with Java2D only; no image files. */
public final class Icons {
    private Icons() {}

    private interface Painter { void paint(Graphics2D g, int size, Color color); }

    private record DrawnIcon(int size, Color color, Painter painter) implements Icon {
        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.translate(x, y);
            painter.paint(g2, size, color);
            g2.dispose();
        }
    }

    private static BasicStroke pen(float w) {
        return new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    public static Icon dot(int size, Color color) {
        return new DrawnIcon(size, color, (g, s, c) -> { g.setColor(c); g.fillOval(1, 1, s - 2, s - 2); });
    }

    public static Icon tick(int size, Color color) {
        return new DrawnIcon(size, color, (g, s, c) -> {
            g.setColor(c);
            g.setStroke(pen(Math.max(2f, s / 8f)));
            g.drawPolyline(new int[]{s * 2 / 10, s * 4 / 10, s * 8 / 10},
                    new int[]{s * 5 / 10, s * 7 / 10, s * 3 / 10}, 3);
        });
    }

    /** Filled circle with a white tick. */
    public static Icon checkCircle(int size, Color color) {
        return new DrawnIcon(size, color, (g, s, c) -> {
            g.setColor(c);
            g.fillOval(0, 0, s, s);
            g.setColor(Color.WHITE);
            g.setStroke(pen(Math.max(2f, s / 9f)));
            g.drawPolyline(new int[]{s * 3 / 10, s * 45 / 100, s * 7 / 10},
                    new int[]{s * 52 / 100, s * 66 / 100, s * 36 / 100}, 3);
        });
    }

    public static Icon info(int size, Color color) { return glyph(size, color, "i"); }

    public static Icon warning(int size, Color color) { return glyph(size, color, "!"); }

    public static Icon error(int size, Color color) { return glyph(size, color, "\u00D7"); }

    private static Icon glyph(int size, Color color, String text) {
        return new DrawnIcon(size, color, (g, s, c) -> {
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 32));
            g.fillOval(0, 0, s, s);
            g.setColor(c);
            g.setFont(UiTheme.FONT_SUBTITLE.deriveFont(Math.max(11f, s * 0.6f)));
            java.awt.FontMetrics fm = g.getFontMetrics();
            g.drawString(text, (s - fm.stringWidth(text)) / 2, (s - fm.getHeight()) / 2 + fm.getAscent());
        });
    }

    /** DAU logo loaded from the client resources, with a vector fallback. */
    public static Icon logo(int size) {
        java.net.URL dauLogo = Icons.class.getResource("/images/logo-dau.png");
        if (dauLogo != null) {
            java.awt.Image scaled = new ImageIcon(dauLogo).getImage()
                    .getScaledInstance(size, size, java.awt.Image.SCALE_SMOOTH);
            return new ImageIcon(scaled);
        }
        return new DrawnIcon(size, UiTheme.PRIMARY, (g, s, c) -> {
            g.setPaint(new GradientPaint(0, 0, new Color(96, 165, 250), s, s, UiTheme.PRIMARY));
            g.fillRoundRect(0, 0, s, s, s / 3, s / 3);
            g.setColor(Color.WHITE);
            g.setStroke(pen(Math.max(2.5f, s / 9f)));
            g.drawPolyline(new int[]{s * 27 / 100, s * 44 / 100, s * 74 / 100},
                    new int[]{s * 52 / 100, s * 68 / 100, s * 34 / 100}, 3);
        });
    }
}
