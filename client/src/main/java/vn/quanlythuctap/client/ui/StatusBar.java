package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;

/** Bottom bar: connection dot + text on the left, last refresh time on the right. */
public class StatusBar extends JPanel {
    private final JLabel connection = new JLabel("Chưa kết nối");
    private final JLabel updated = new JLabel(" ");

    public StatusBar() {
        super(new BorderLayout(UiTheme.SP_2, 0));
        setBackground(UiTheme.BG_CARD);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER),
                BorderFactory.createEmptyBorder(8, UiTheme.SP_2, 8, UiTheme.SP_2)));
        connection.setFont(UiTheme.FONT_SMALL);
        connection.setForeground(UiTheme.TEXT_SECONDARY);
        connection.setIconTextGap(8);
        connection.setIcon(Icons.dot(10, UiTheme.TEXT_MUTED));
        updated.setFont(UiTheme.FONT_SMALL);
        updated.setForeground(UiTheme.TEXT_MUTED);
        add(connection, BorderLayout.WEST);
        add(updated, BorderLayout.EAST);
    }

    /** Green dot when connected, red when lost, amber while connecting. */
    public void setConnection(String text, Color dot) {
        connection.setText(text);
        connection.setIcon(Icons.dot(10, dot));
    }

    public void touch() {
        updated.setText("Cập nhật lúc " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")));
    }

    public void setMessage(String text) { updated.setText(text); }
}
