package vn.quanlythuctap.client.ui;

import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JPanel;

/** White card with rounded corners (12px), a hairline border and a very soft two-layer shadow. */
public class RoundedPanel extends JPanel {
    private static final int SHADOW = 4;
    private final int radius;
    private Color fill = UiTheme.BG_CARD;

    public RoundedPanel(LayoutManager layout, int padding) {
        this(layout, padding, UiTheme.RADIUS_CARD);
    }

    public RoundedPanel(LayoutManager layout, int padding, int radius) {
        super(layout);
        this.radius = radius;
        setOpaque(false);
        int p = padding + SHADOW;
        setBorder(BorderFactory.createEmptyBorder(p, p, p, p));
    }

    public RoundedPanel fill(Color color) {
        this.fill = color;
        repaint();
        return this;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int cw = getWidth() - SHADOW * 2;
        int ch = getHeight() - SHADOW * 2 - 1;
        for (int i = SHADOW; i >= 1; i--) {
            g2.setColor(new Color(15, 23, 42, i == 1 ? 10 : 5));
            g2.fillRoundRect(SHADOW - i, SHADOW - i + 1, cw + i * 2, ch + i * 2, radius + i, radius + i);
        }
        g2.setColor(fill);
        g2.fillRoundRect(SHADOW, SHADOW, cw, ch, radius, radius);
        g2.setColor(UiTheme.BORDER);
        g2.drawRoundRect(SHADOW, SHADOW, cw - 1, ch - 1, radius, radius);
        g2.dispose();
        super.paintComponent(g);
    }
}
