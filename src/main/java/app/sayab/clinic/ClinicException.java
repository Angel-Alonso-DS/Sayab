package app.sayab.clinic;

/**
 * A clinical operation was refused or failed. The messages are fixed Spanish texts, fit to be
 * shown to the user: they never carry data, and no cause is attached.
 */
public class ClinicException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    ClinicException(String message) {
        super(message);
    }

    /** The time is taken by another appointment. */
    public static final class SlotTaken extends ClinicException {

        private static final long serialVersionUID = 1L;

        SlotTaken() {
            super("Horario ocupado.");
        }
    }

    /** Data required by the operation are missing or not valid. */
    public static final class MissingData extends ClinicException {

        private static final long serialVersionUID = 1L;

        MissingData(String message) {
            super(message);
        }
    }

    /** The clinical rules do not allow the operation in the current state. */
    public static final class NotAllowed extends ClinicException {

        private static final long serialVersionUID = 1L;

        NotAllowed(String message) {
            super(message);
        }
    }

    /** There is no record with that identifier. */
    public static final class NotFound extends ClinicException {

        private static final long serialVersionUID = 1L;

        NotFound() {
            super("No se encontró el registro.");
        }
    }

    /** Another patient has the same CURP. */
    public static final class DuplicateCurp extends ClinicException {

        private static final long serialVersionUID = 1L;

        DuplicateCurp() {
            super("Ya hay un paciente con esa CURP.");
        }
    }

    /** The doctor's profile has to be created first. */
    public static final class ProfileRequired extends ClinicException {

        private static final long serialVersionUID = 1L;

        ProfileRequired() {
            super("Primero hay que crear el perfil de la médica.");
        }
    }
}
