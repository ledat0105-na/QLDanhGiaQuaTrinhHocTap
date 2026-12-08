package vn.quanlythuctap.client.ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Deep-blue brand block used on the left half of the login screen. */
public class BrandPanel extends JPanel {
    public BrandPanel(String title, String slogan, String... bullets) {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(UiTheme.SP_4 * 2, UiTheme.SP_4 + 16, UiTheme.SP_4, UiTheme.SP_4));
        JLabel logo = new JLabel(Icons.logo(48));
        logo.setAlignmentX(LEFT_ALIGNMENT);
        add(logo);
        add(Box.createVerticalStrut(UiTheme.SP_3));
        JLabel name = new JLabel(title);
        name.setFont(UiTheme.FONT_TITLE.deriveFont(30f));
        name.setForeground(Color.WHITE);
        name.setAlignmentX(LEFT_ALIGNMENT);
        add(name);
        add(Box.createVerticalStrut(UiTheme.SP_1));
        JLabel sub = new JLabel(slogan);
        sub.setFont(UiTheme.FONT_BODY.deriveFont(15f));
        sub.setForeground(new Color(191, 219, 254));
        sub.setAlignmentX(LEFT_ALIGNMENT);
        add(sub);
        add(Box.createVerticalStrut(UiTheme.SP_4));
        for (String bullet : bullets) {
            JLabel l = new JLabel("<html><body style='width:340px'>" + bullet + "</body></html>",
                    Icons.checkCircle(18, new Color(255, 255, 255, 70)), JLabel.LEFT);
            l.setIconTextGap(10);
            l.setFont(UiTheme.FONT_BODY);
            l.setForeground(new Color(226, 232, 240));
            l.setAlignmentX(LEFT_ALIGNMENT);
            l.setMaximumSize(new Dimension(420, 44));
            add(l);
            add(Box.createVerticalStrut(UiTheme.SP_1 + 2));
        }
        add(Box.createVerticalGlue());
    }

    @Override
    public Dimension getMinimumSize() { return new Dimension(300, 200); }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setPaint(new GradientPaint(0, 0, UiTheme.BG_HEADER, getWidth(), getHeight(), new Color(30, 64, 175)));
        g2.fillRect(0, 0, getWidth(), getHeight());
        g2.setColor(new Color(255, 255, 255, 14));
        g2.fillOval(getWidth() - 220, getHeight() - 240, 360, 360);
        g2.fillOval(-120, -120, 260, 260);
        g2.dispose();
        super.paintComponent(g);
    }
}
