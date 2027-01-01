package app.sayab.ui.common;

import app.sayab.clinic.Appointments;

/** The CSS classes of the states of an appointment (U-UI-2). */
public final class StatusStyle {

    private StatusStyle() {
    }

    private static String key(Appointments.Status status) {
        return switch (status) {
            case PENDING -> "pendiente";
            case DONE -> "realizada";
            case MISSED -> "ausente";
            case CANCELLED -> "cancelada";
        };
    }

    /** For the block in the agenda. */
    public static String block(Appointments.Status status) {
        return "cita-" + key(status);
    }

    /** For the text in lists. */
    public static String text(Appointments.Status status) {
        return "estado-" + key(status);
    }
}
