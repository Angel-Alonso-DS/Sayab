package app.sayab.ui.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;

/**
 * Dates are shown as 25/DIC/2026 (D-038) and typed as 25/12/2026 (D-042); times of 24 hours.
 */
public final class Formats {

    public static final Locale LOCALE = Locale.of("es", "MX");

    private static final DateTimeFormatter WRITTEN = DateTimeFormatter.ofPattern("dd/MM/uuuu");
    // Day and month may be typed with one digit; 31/02 is refused, not moved.
    private static final DateTimeFormatter TYPED =
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);
    private static final List<String> MONTHS = List.of("Enero", "Febrero", "Marzo", "Abril",
            "Mayo", "Junio", "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre",
            "Diciembre");
    private static final List<String> DAYS =
            List.of("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private Formats() {
    }

    /** A count, with the thousands apart: 2 400. */
    public static String number(int count) {
        return String.format(Locale.ROOT, "%,d", count).replace(',', '\u00a0');
    }

    public static String date(LocalDate date) {
        return date == null ? "" : "%02d/%s/%04d".formatted(date.getDayOfMonth(),
                MONTHS.get(date.getMonthValue() - 1).substring(0, 3).toUpperCase(Locale.ROOT),
                date.getYear());
    }

    /** As it is written in a date field. */
    public static String typed(LocalDate date) {
        return date == null ? "" : WRITTEN.format(date);
    }

    /** Null if the text is not a date of the form día/mes/año. */
    public static LocalDate parseDate(String text) {
        if (text == null) {
            return null;
        }
        try {
            return LocalDate.parse(text.strip(), TYPED);
        } catch (DateTimeParseException e) {
            return null;
        }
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

    /** As in "Diciembre 2026". */
    public static String month(YearMonth month) {
        return MONTHS.get(month.getMonthValue() - 1) + " " + month.getYear();
    }

    public static String dayName(LocalDate date) {
        return DAYS.get(date.getDayOfWeek().getValue() - 1);
    }
}
