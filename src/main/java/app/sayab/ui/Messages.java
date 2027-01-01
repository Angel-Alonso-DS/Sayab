package app.sayab.ui;

import app.sayab.backup.BackupException;
import app.sayab.clinic.ClinicException;
import app.sayab.documents.DocumentException;
import app.sayab.security.AccessException;
import java.time.Duration;

/** Only the fixed messages of the layers reach the screen, never that of another error. */
public final class Messages {

    public static final String GENERIC = "No se pudo terminar. Intente de nuevo y, si vuelve a"
            + " pasar, cierre y abra Sayab.";

    private Messages() {
    }

    /** The wait after too many failures, to be said while it lasts; empty when there is none. */
    public static String waiting(Duration left) {
        if (!left.isPositive()) {
            return "";
        }
        // A second begun counts as one left.
        long seconds = left.plusMillis(999).toSeconds();
        return "Demasiados intentos. Podrá intentarlo de nuevo en %02d:%02d."
                .formatted(seconds / 60, seconds % 60);
    }

    public static String of(Throwable error) {
        return switch (error) {
            case ClinicException e -> e.getMessage();
            case AccessException e -> e.getMessage();
            case BackupException e -> e.getMessage();
            case DocumentException e -> e.getMessage();
            default -> GENERIC;
        };
    }
}
