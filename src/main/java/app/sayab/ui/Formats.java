package app.sayab.ui;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;

/** Spanish presentation of dates and stored codes. */
final class Formats {

    static final Locale LOCALE = Locale.of("es", "MX");

    private Formats() {
    }

    /** As in the official design: 10/AGO/2026. */
    static String date(LocalDate date) {
        String month = date.getMonth().getDisplayName(TextStyle.SHORT, LOCALE)
                .replace(".", "").toUpperCase(LOCALE);
        return "%02d/%s/%d".formatted(date.getDayOfMonth(), month, date.getYear());
    }

    static String monthAndYear(LocalDate date) {
        String month = date.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, LOCALE);
        return month.substring(0, 1).toUpperCase(LOCALE) + month.substring(1) + " "
                + date.getYear();
    }

    static String appointmentStatus(String code) {
        return switch (code) {
            case "agendada" -> "Pendiente";
            case "completada" -> "Realizada";
            case "cancelada" -> "Cancelada";
            case "no_asistio" -> "No se presentó";
            default -> code;
        };
    }
}
