package vn.quanlythuctap.client.ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import javax.swing.border.AbstractBorder;

/** Rounded hairline border that also fills the outer corners with the parent background. */
public final class RoundedBorder extends AbstractBorder {
    private final Color color;
    private final int thickness;
    private final int radius;
    private final Insets padding;

    public RoundedBorder(Color color, int thickness, int radius, Insets padding) {
        this.color = color;
        this.thickness = thickness;
        this.radius = radius;
        this.padding = padding;
    }

    @Override
    public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Component parent = c.getParent();
        if (parent != null && parent.getBackground() != null) {
            Area corners = new Area(new java.awt.Rectangle(x, y, w, h));
            corners.subtract(new Area(new RoundRectangle2D.Float(x, y, w, h, radius * 2f, radius * 2f)));
            g2.setColor(parent.getBackground());
            g2.fill(corners);
        }
        g2.setColor(color);
        g2.setStroke(new java.awt.BasicStroke(thickness));
        float half = thickness / 2f;
        g2.draw(new RoundRectangle2D.Float(x + half, y + half, w - thickness, h - thickness,
                radius * 2f - thickness, radius * 2f - thickness));
        g2.dispose();
    }

    @Override
    public Insets getBorderInsets(Component c) {
        return new Insets(padding.top + thickness, padding.left + thickness,
                padding.bottom + thickness, padding.right + thickness);
    }

    @Override
    public Insets getBorderInsets(Component c, Insets insets) {
        Insets i = getBorderInsets(c);
        insets.set(i.top, i.left, i.bottom, i.right);
        return insets;
    }
}
