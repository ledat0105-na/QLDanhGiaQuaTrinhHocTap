package vn.quanlythuctap.server.ui;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;

/**
 * Lightweight 2D horizontal bar chart for Dark Dashboard analytics.
 */
public final class StatsBarChartPanel extends JPanel {
    public record Bar(String label, long value, Color color) {}

    private final String title;
    private List<Bar> bars = List.of();

    public StatsBarChartPanel(String title) {
        this.title = title;
        setBackground(DarkTheme.BG_CARD);
        setBorder(DarkTheme.cardBorder());
        setPreferredSize(new Dimension(320, 145));
    }

    public void setBars(List<Bar> bars) {
        this.bars = bars == null ? List.of() : bars;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setFont(DarkTheme.FONT_SUBTITLE);
            g2.setColor(DarkTheme.TEXT_PRIMARY);
            g2.drawString(title, 16, 26);

            if (bars.isEmpty()) return;
            long max = 1;
            for (Bar b : bars) max = Math.max(max, b.value());

            int y = 46;
            int width = getWidth() - 180;
            for (Bar b : bars) {
                g2.setFont(DarkTheme.FONT_BODY);
                g2.setColor(DarkTheme.TEXT_MUTED);
                g2.drawString(b.label(), 16, y + 13);

                int barX = 115;
                int barW = Math.max(4, (int) Math.round((width * (double) b.value()) / max));
                g2.setColor(DarkTheme.BG_APP);
                g2.fillRoundRect(barX, y + 2, Math.max(20, width), 14, 6, 6);

                g2.setColor(b.color());
                g2.fillRoundRect(barX, y + 2, Math.min(barW, Math.max(20, width)), 14, 6, 6);

                g2.setColor(DarkTheme.TEXT_PRIMARY);
                g2.drawString(String.valueOf(b.value()), barX + Math.max(20, width) + 10, y + 13);
                y += 26;
            }
        } finally {
            g2.dispose();
        }
    }
}
