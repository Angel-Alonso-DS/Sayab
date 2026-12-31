package app.sayab.ui;

import app.sayab.backup.BackupException;
import app.sayab.clinic.ClinicException;
import app.sayab.documents.DocumentException;
import app.sayab.security.AccessException;

/** Only the fixed messages of the layers reach the screen, never that of another error. */
public final class Messages {

    public static final String GENERIC = "No se pudo completar la operación.";

    private Messages() {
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
