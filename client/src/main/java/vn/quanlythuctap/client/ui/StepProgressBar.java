package vn.quanlythuctap.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;

/** Horizontal step tracker: done = green tick, current = blue emphasised, upcoming = grey. */
public class StepProgressBar extends JComponent {
    private final List<String> steps;
    private int current;

    public StepProgressBar(List<String> steps) {
        this.steps = List.copyOf(steps);
        setOpaque(false);
    }

    /** Index of the current step; -1 = none reached, steps.size() = everything finished. */
    public void setCurrent(int index) {
        this.current = index;
        repaint();
    }

    public int getCurrent() { return current; }

    @Override
    public Dimension getPreferredSize() { return new Dimension(720, 84); }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int n = steps.size();
        int cell = getWidth() / n;
        int r = 12;
        int cy = r + 6;
        for (int i = 0; i < n; i++) {
            int cx = cell * i + cell / 2;
            if (i < n - 1) {
                int nx = cell * (i + 1) + cell / 2;
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(i < current ? UiTheme.SUCCESS : UiTheme.BORDER);
                g2.drawLine(cx + r + 5, cy, nx - r - 5, cy);
            }
            boolean done = i < current;
            boolean now = i == current;
            if (now) {
                g2.setColor(new Color(UiTheme.PRIMARY.getRed(), UiTheme.PRIMARY.getGreen(), UiTheme.PRIMARY.getBlue(), 40));
                g2.fillOval(cx - r - 5, cy - r - 5, (r + 5) * 2, (r + 5) * 2);
            }
            if (done) {
                Icons.checkCircle(r * 2, UiTheme.SUCCESS).paintIcon(this, g2, cx - r, cy - r);
            } else if (now) {
                g2.setColor(UiTheme.PRIMARY);
                g2.fillOval(cx - r, cy - r, r * 2, r * 2);
                drawCentered(g2, String.valueOf(i + 1), cx, cy, Color.WHITE, UiTheme.FONT_BOLD);
            } else {
                g2.setColor(Color.WHITE);
                g2.fillOval(cx - r, cy - r, r * 2, r * 2);
                g2.setColor(UiTheme.BORDER_INPUT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawOval(cx - r + 1, cy - r + 1, r * 2 - 2, r * 2 - 2);
                drawCentered(g2, String.valueOf(i + 1), cx, cy, UiTheme.TEXT_MUTED, UiTheme.FONT_SMALL);
            }
            Font font = now ? UiTheme.FONT_BOLD.deriveFont(12f) : UiTheme.FONT_SMALL;
            g2.setFont(font);
            g2.setColor(now ? UiTheme.TEXT_PRIMARY : done ? UiTheme.TEXT_SECONDARY : UiTheme.TEXT_MUTED);
            FontMetrics fm = g2.getFontMetrics();
            int y = cy + r + 8 + fm.getAscent();
            for (String line : wrap(steps.get(i), fm, cell - 8)) {
                g2.drawString(line, cx - fm.stringWidth(line) / 2, y);
                y += fm.getHeight();
            }
        }
        g2.dispose();
    }

    private static void drawCentered(Graphics2D g2, String text, int cx, int cy, Color color, Font font) {
        g2.setFont(font);
        g2.setColor(color);
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(text, cx - fm.stringWidth(text) / 2, cy - fm.getHeight() / 2 + fm.getAscent());
    }

    private static List<String> wrap(String text, FontMetrics fm, int maxWidth) {
        List<String> lines = new ArrayList<>();
        if (fm.stringWidth(text) <= maxWidth || !text.contains(" ")) {
            lines.add(text);
            return lines;
        }
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            String candidate = line.isEmpty() ? w : line + " " + w;
            if (fm.stringWidth(candidate) > maxWidth && !line.isEmpty()) {
                lines.add(line.toString());
                line = new StringBuilder(w);
            } else {
                line = new StringBuilder(candidate);
            }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        return lines;
    }
}
