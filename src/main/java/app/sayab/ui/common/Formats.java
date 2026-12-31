package app.sayab.ui.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Dates as 25/DIC/2026 and times of 24 hours (design §6). */
public final class Formats {

    public static final Locale LOCALE = Locale.of("es", "MX");

    private static final List<String> MONTHS = List.of("ENE", "FEB", "MAR", "ABR", "MAY", "JUN",
            "JUL", "AGO", "SEP", "OCT", "NOV", "DIC");
    private static final List<String> DAYS =
            List.of("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private Formats() {
    }

    public static String date(LocalDate date) {
        return date == null ? "" : "%02d/%s/%04d".formatted(date.getDayOfMonth(),
                MONTHS.get(date.getMonthValue() - 1), date.getYear());
    }

    public static String date(Instant instant, ZoneId zone) {
        return instant == null ? "" : date(LocalDate.ofInstant(instant, zone));
    }

    public static String time(LocalDateTime time) {
        return TIME.format(time);
    }

    public static String time(LocalTime time) {
        return TIME.format(time);
    }

    public static String dayName(LocalDate date) {
        return DAYS.get(date.getDayOfWeek().getValue() - 1);
    }
}
