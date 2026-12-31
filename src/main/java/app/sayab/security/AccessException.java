package app.sayab.security;

import java.time.Duration;

/**
 * Access was refused or failed. The messages are fixed Spanish texts, fit to be shown to the
 * user: they never carry a secret or data, and no cause is attached.
 */
public class AccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    AccessException(String message) {
        super(message);
    }

    /** It does not say which of the two was wrong (CA-01.2). */
    public static final class WrongCredentials extends AccessException {

        private static final long serialVersionUID = 1L;

        WrongCredentials() {
            super("Usuario o contraseña incorrectos.");
        }
    }

    public static final class WrongRecoveryCode extends AccessException {

        private static final long serialVersionUID = 1L;

        WrongRecoveryCode() {
            super("El código de recuperación no es correcto.");
        }
    }

    /** Too many failures in a row. The attempt was not evaluated. */
    public static final class Wait extends AccessException {

        private static final long serialVersionUID = 1L;

        private final Duration remaining;

        Wait(Duration remaining) {
            super("Demasiados intentos. Espere antes de volver a intentar.");
            this.remaining = remaining;
        }

        public Duration remaining() {
            return remaining;
        }
    }

    /** The username or the password chosen does not meet the rules. */
    public static final class NotAccepted extends AccessException {

        private static final long serialVersionUID = 1L;

        NotAccepted(String message) {
            super(message);
        }
    }

    /** Neither copy of the key file can be used. */
    public static final class KeyFileDamaged extends AccessException {

        private static final long serialVersionUID = 1L;

        KeyFileDamaged() {
            super("El archivo de claves está dañado. Restaure un respaldo.");
        }
    }

    /** The first start has not happened, or has already happened. */
    public static final class NotAvailable extends AccessException {

        private static final long serialVersionUID = 1L;

        NotAvailable(String message) {
            super(message);
        }
    }
}
