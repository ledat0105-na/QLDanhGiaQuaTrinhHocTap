package vn.quanlythuctap.client.ui;

import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JLabel;

/** Fully rounded status chip coloured by {@link UiTheme.Tone}. */
public class PillBadge extends JLabel {
    private UiTheme.Tone tone;

    public PillBadge(String text, UiTheme.Tone tone) {
        super(text);
        setOpaque(false);
        setFont(UiTheme.FONT_CAPTION.deriveFont(12f));
        setBorder(BorderFactory.createEmptyBorder(3, 12, 3, 12));
        setTone(tone);
    }

    public void setTone(UiTheme.Tone tone) {
        this.tone = tone;
        setForeground(tone.fg);
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(fm.stringWidth(getText()) + 24, fm.getHeight() + 8);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(tone.bg);
        g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
        g2.dispose();
        super.paintComponent(g);
    }
}
