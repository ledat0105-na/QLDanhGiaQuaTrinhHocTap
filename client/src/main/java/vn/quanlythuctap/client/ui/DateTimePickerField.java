package vn.quanlythuctap.client.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.text.ParseException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Calendar;
import java.util.Date;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerDateModel;

/** Date calendar plus a clock spinner, serialized as yyyy-MM-dd'T'HH:mm:ss. */
public final class DateTimePickerField extends JPanel {
    private static final DateTimeFormatter ISO_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private final DatePickerField date;
    private final JSpinner time;

    public DateTimePickerField(LocalDateTime initial) {
        super(new BorderLayout(8, 0));
        setOpaque(false);
        LocalDateTime value = initial == null ? LocalDateTime.now().withSecond(0).withNano(0) : initial;
        date = new DatePickerField(value.toLocalDate());
        Date timeValue = Date.from(value.toLocalTime().atDate(LocalDate.now()).atZone(ZoneId.systemDefault()).toInstant());
        time = new JSpinner(new SpinnerDateModel(timeValue, null, null, Calendar.MINUTE));
        time.setEditor(new JSpinner.DateEditor(time, "HH:mm"));
        time.setPreferredSize(new Dimension(90, 36));
        add(date, BorderLayout.CENTER);
        JPanel clock = new JPanel(new BorderLayout(4, 0));
        clock.setOpaque(false);
        clock.add(new JLabel("Giờ"), BorderLayout.WEST);
        clock.add(time, BorderLayout.CENTER);
        add(clock, BorderLayout.EAST);
    }

    public LocalDateTime getDateTime() {
        LocalDate selectedDate = date.getDate();
        if (selectedDate == null) return null;
        try {
            time.commitEdit();
        } catch (ParseException error) {
            throw new IllegalArgumentException("Giờ phải có định dạng HH:mm.", error);
        }
        LocalTime selectedTime = ((Date) time.getValue()).toInstant().atZone(ZoneId.systemDefault()).toLocalTime();
        return LocalDateTime.of(selectedDate, selectedTime.withSecond(0).withNano(0));
    }

    public String getIsoDateTime() {
        LocalDateTime value = getDateTime();
        return value == null ? "" : ISO_DATE_TIME.format(value);
    }
}
