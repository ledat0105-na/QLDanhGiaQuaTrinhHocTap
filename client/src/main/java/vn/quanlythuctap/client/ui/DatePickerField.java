package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

/** Read-only date field with a small built-in month calendar. The wire value remains ISO-8601. */
public final class DatePickerField extends JPanel {
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final String[] WEEKDAYS = {"T2", "T3", "T4", "T5", "T6", "T7", "CN"};

    private final JTextField display = new JTextField(10);
    private final JButton choose = UiTheme.styleSecondaryButton(new JButton("Chọn ngày"));
    private LocalDate date;

    public DatePickerField() {
        this(null);
    }

    public DatePickerField(LocalDate initialDate) {
        super(new BorderLayout(6, 0));
        setOpaque(false);
        UiTheme.styleInput(display);
        display.setEditable(false);
        display.setBackground(UiTheme.BG_CARD);
        display.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        choose.setPreferredSize(new Dimension(94, 36));
        add(display, BorderLayout.CENTER);
        add(choose, BorderLayout.EAST);
        choose.addActionListener(event -> openCalendar());
        display.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent event) { openCalendar(); }
        });
        setDate(initialDate);
    }

    public LocalDate getDate() { return date; }
    public String getIsoDate() { return date == null ? "" : date.toString(); }

    public void setDate(LocalDate value) {
        date = value;
        display.setText(value == null ? "" : DISPLAY.format(value));
    }

    public void setIsoDate(String value) {
        if (value == null || value.isBlank()) { setDate(null); return; }
        setDate(LocalDate.parse(value.trim()));
    }

    private void openCalendar() {
        YearMonth[] month = {YearMonth.from(date == null ? LocalDate.now() : date)};
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), "Chọn ngày", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);

        JPanel content = new JPanel(new BorderLayout(8, 10));
        content.setBackground(UiTheme.BG_CARD);
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 10, 12));
        JPanel monthBar = new JPanel(new BorderLayout(8, 0));
        monthBar.setOpaque(false);
        JButton previous = UiTheme.styleSecondaryButton(new JButton("‹"));
        JButton next = UiTheme.styleSecondaryButton(new JButton("›"));
        previous.setPreferredSize(new Dimension(40, 34));
        next.setPreferredSize(new Dimension(40, 34));
        JLabel monthLabel = new JLabel("", SwingConstants.CENTER);
        monthLabel.setFont(UiTheme.FONT_SUBTITLE);
        monthLabel.setForeground(UiTheme.TEXT_PRIMARY);
        monthBar.add(previous, BorderLayout.WEST);
        monthBar.add(monthLabel, BorderLayout.CENTER);
        monthBar.add(next, BorderLayout.EAST);
        content.add(monthBar, BorderLayout.NORTH);

        JPanel calendar = new JPanel(new GridLayout(7, 7, 4, 4));
        calendar.setOpaque(false);
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            monthLabel.setText(month[0].format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("vi-VN"))));
            calendar.removeAll();
            for (String weekday : WEEKDAYS) {
                JLabel label = new JLabel(weekday, SwingConstants.CENTER);
                label.setFont(UiTheme.FONT_CAPTION);
                label.setForeground(UiTheme.TEXT_MUTED);
                calendar.add(label);
            }
            LocalDate first = month[0].atDay(1);
            int offset = first.getDayOfWeek().getValue() - 1;
            LocalDate today = LocalDate.now();
            for (int cell = 0; cell < 42; cell++) {
                LocalDate value = first.plusDays(cell - offset);
                JButton day = new JButton(Integer.toString(value.getDayOfMonth()));
                day.setFont(UiTheme.FONT_BODY);
                day.setMargin(new java.awt.Insets(2, 2, 2, 2));
                day.setEnabled(YearMonth.from(value).equals(month[0]));
                day.setOpaque(true);
                day.setBackground(value.equals(date) ? UiTheme.PRIMARY : UiTheme.BG_CARD);
                day.setForeground(value.equals(date) ? Color.WHITE : UiTheme.TEXT_PRIMARY);
                day.setBorder(BorderFactory.createLineBorder(value.equals(today) ? UiTheme.ACCENT_GOLD : UiTheme.BORDER));
                day.addActionListener(event -> { setDate(value); dialog.dispose(); });
                calendar.add(day);
            }
            calendar.revalidate();
            calendar.repaint();
        };
        previous.addActionListener(event -> { month[0] = month[0].minusMonths(1); render[0].run(); });
        next.addActionListener(event -> { month[0] = month[0].plusMonths(1); render[0].run(); });
        render[0].run();
        content.add(calendar, BorderLayout.CENTER);

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        footer.setOpaque(false);
        JButton clear = UiTheme.styleSecondaryButton(new JButton("Xóa ngày"));
        JButton todayButton = UiTheme.stylePrimaryButton(new JButton("Hôm nay"));
        clear.addActionListener(event -> { setDate(null); dialog.dispose(); });
        todayButton.addActionListener(event -> { setDate(LocalDate.now()); dialog.dispose(); });
        footer.add(clear);
        footer.add(todayButton);
        content.add(footer, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.setSize(340, 360);
        dialog.setResizable(false);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }
}
