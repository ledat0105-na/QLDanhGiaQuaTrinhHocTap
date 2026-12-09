package vn.quanlythuctap.client;

import java.awt.Color;
import java.awt.Font;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.border.Border;
import javax.swing.text.JTextComponent;
import vn.quanlythuctap.client.ui.UiTheme.Tone;

/**
 * Thin facade kept for the existing windows. The real design system lives in
 * {@link vn.quanlythuctap.client.ui.UiTheme}; nothing is defined here.
 */
final class UiTheme {
    private UiTheme() {}

    static final Color BG_APP = vn.quanlythuctap.client.ui.UiTheme.BG_APP;
    static final Color BG_CARD = vn.quanlythuctap.client.ui.UiTheme.BG_CARD;
    static final Color BG_HEADER = vn.quanlythuctap.client.ui.UiTheme.BG_HEADER;
    static final Color BRAND_RED = vn.quanlythuctap.client.ui.UiTheme.BRAND_RED;
    static final Color ACCENT_GOLD = vn.quanlythuctap.client.ui.UiTheme.ACCENT_GOLD;
    static final Color PRIMARY = vn.quanlythuctap.client.ui.UiTheme.PRIMARY;
    static final Color SUCCESS = vn.quanlythuctap.client.ui.UiTheme.SUCCESS;
    static final Color DANGER = vn.quanlythuctap.client.ui.UiTheme.DANGER;
    static final Color WARNING = vn.quanlythuctap.client.ui.UiTheme.WARNING;
    static final Color TEXT_PRIMARY = vn.quanlythuctap.client.ui.UiTheme.TEXT_PRIMARY;
    static final Color TEXT_SECONDARY = vn.quanlythuctap.client.ui.UiTheme.TEXT_SECONDARY;
    static final Color TEXT_MUTED = vn.quanlythuctap.client.ui.UiTheme.TEXT_MUTED;
    static final Color BORDER = vn.quanlythuctap.client.ui.UiTheme.BORDER;
    static final Font FONT_TITLE = vn.quanlythuctap.client.ui.UiTheme.FONT_TITLE;
    static final Font FONT_SUBTITLE = vn.quanlythuctap.client.ui.UiTheme.FONT_SUBTITLE;
    static final Font FONT_BODY = vn.quanlythuctap.client.ui.UiTheme.FONT_BODY;
    static final Font FONT_BOLD = vn.quanlythuctap.client.ui.UiTheme.FONT_BOLD;
    static final Font FONT_SMALL = vn.quanlythuctap.client.ui.UiTheme.FONT_SMALL;
    static final Font FONT_CAPTION = vn.quanlythuctap.client.ui.UiTheme.FONT_CAPTION;
    static final Color BORDER_INPUT = vn.quanlythuctap.client.ui.UiTheme.BORDER_INPUT;
    static final int SP_1 = vn.quanlythuctap.client.ui.UiTheme.SP_1;
    static final int SP_2 = vn.quanlythuctap.client.ui.UiTheme.SP_2;
    static final int SP_3 = vn.quanlythuctap.client.ui.UiTheme.SP_3;
    static final int SP_4 = vn.quanlythuctap.client.ui.UiTheme.SP_4;

    static javax.swing.JLabel caption(String text) { return vn.quanlythuctap.client.ui.UiTheme.caption(text); }

    static void installGlobalDefaults() { vn.quanlythuctap.client.ui.UiTheme.installGlobalDefaults(); }

    static JButton stylePrimaryButton(JButton b) { return vn.quanlythuctap.client.ui.UiTheme.stylePrimaryButton(b); }

    /** Approve / confirm actions use the single accent colour. */
    static JButton styleSuccessButton(JButton b) { return vn.quanlythuctap.client.ui.UiTheme.stylePrimaryButton(b); }

    static JButton styleSecondaryButton(JButton b) { return vn.quanlythuctap.client.ui.UiTheme.styleSecondaryButton(b); }

    static JButton styleDangerButton(JButton b) { return vn.quanlythuctap.client.ui.UiTheme.styleDangerButton(b); }

    static void styleInput(JTextComponent field) { vn.quanlythuctap.client.ui.UiTheme.styleInput(field); }

    static void styleCombo(JComboBox<?> combo) { vn.quanlythuctap.client.ui.UiTheme.styleCombo(combo); }

    static JPanel styleCard(JPanel panel) { return vn.quanlythuctap.client.ui.UiTheme.styleCard(panel); }

    static Border cardBorder(String title) { return vn.quanlythuctap.client.ui.UiTheme.cardBorder(title); }

    static void styleScroll(JScrollPane scroll) { vn.quanlythuctap.client.ui.UiTheme.styleScroll(scroll); }

    static void styleTable(JTable table, int... badgeColumns) {
        vn.quanlythuctap.client.ui.UiTheme.styleTable(table, badgeColumns);
    }

    static Tone toneOf(String text) { return vn.quanlythuctap.client.ui.UiTheme.toneOf(text); }
}
