package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.text.JTextComponent;

/** Label above the input, inline error message below it (hidden until {@link #setError}). */
public class LabeledField extends JPanel {
    private final JLabel error = new JLabel(" ");

    public LabeledField(String label, JComponent input) {
        super(new BorderLayout(0, 6));
        setOpaque(false);
        JLabel title = new JLabel(label);
        title.setFont(UiTheme.FONT_BOLD.deriveFont(12f));
        title.setForeground(UiTheme.TEXT_SECONDARY);
        add(title, BorderLayout.NORTH);
        if (input instanceof JTextComponent text) UiTheme.styleInput(text);
        if (input instanceof JScrollPane scroll) UiTheme.styleScroll(scroll);
        add(input, BorderLayout.CENTER);
        error.setFont(UiTheme.FONT_SMALL);
        error.setForeground(UiTheme.DANGER);
        error.setVisible(false);
        error.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 0));
        add(error, BorderLayout.SOUTH);
    }

    public void setError(String message) {
        boolean show = message != null && !message.isBlank();
        error.setText(show ? message : " ");
        error.setVisible(show);
        revalidate();
    }

    public void clearError() { setError(null); }
}
