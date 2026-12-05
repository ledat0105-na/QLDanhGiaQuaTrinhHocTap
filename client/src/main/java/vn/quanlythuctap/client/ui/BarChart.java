package vn.quanlythuctap.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.JComponent;

/** Minimal vertical bar chart drawn with Java2D. */
public class BarChart extends JComponent {
    private Map<String, Integer> data = new LinkedHashMap<>();

    public BarChart() { setOpaque(false); }

    public void setData(Map<String, Integer> values) {
        this.data = new LinkedHashMap<>(values);
        repaint();
    }

    @Override
    public Dimension getPreferredSize() { return new Dimension(520, 220); }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int left = 8, right = 8, top = 22, bottom = 36;
        int w = getWidth() - left - right;
        int h = getHeight() - top - bottom;
        int max = Math.max(1, data.values().stream().mapToInt(Integer::intValue).max().orElse(1));
        g2.setStroke(new BasicStroke(1f));
        g2.setFont(UiTheme.FONT_SMALL);
        FontMetrics fm = g2.getFontMetrics();
        for (int i = 0; i <= 4; i++) {
            int y = top + h - h * i / 4;
            g2.setColor(i == 0 ? UiTheme.BORDER_INPUT : UiTheme.BORDER);
            g2.drawLine(left, y, left + w, y);
        }
        int n = Math.max(1, data.size());
        int cell = w / n;
        int barW = Math.min(44, Math.max(14, cell * 3 / 5));
        int i = 0;
        for (Map.Entry<String, Integer> e : data.entrySet()) {
            int cx = left + cell * i + cell / 2;
            int bh = (int) Math.round(h * (e.getValue() / (double) max));
            g2.setColor(UiTheme.PRIMARY);
            if (bh > 0) g2.fillRoundRect(cx - barW / 2, top + h - bh, barW, bh, 8, 8);
            if (bh > 8) g2.fillRect(cx - barW / 2, top + h - 8, barW, 8);
            g2.setColor(UiTheme.TEXT_PRIMARY);
            String value = String.valueOf(e.getValue());
            g2.drawString(value, cx - fm.stringWidth(value) / 2, top + h - bh - 6);
            g2.setColor(UiTheme.TEXT_MUTED);
            String label = e.getKey();
            while (label.length() > 3 && fm.stringWidth(label) > cell - 4) label = label.substring(0, label.length() - 2) + "\u2026";
            g2.drawString(label, cx - fm.stringWidth(label) / 2, top + h + 20);
            i++;
        }
        g2.dispose();
    }
}
