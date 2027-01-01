package app.sayab.security;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.ClinicException;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * The way into a data directory: first start, login and recovery (RQ-32, RQ-33, RQ-41). Secrets
 * are received as arrays, which the caller wipes.
 */
public final class Access {

    private static final Logger LOG = Logger.getLogger(Access.class.getName());
    private static final String BUILDING = Database.FILE_NAME + ".new";

    private final Path directory;
    private final Clock clock;
    private final KeyFile keys;
    private final Attempts attempts;

    public Access(Path directory, Clock clock) {
        this.directory = directory;
        this.clock = clock;
        this.keys = KeyFile.in(directory);
        this.attempts = new Attempts(directory, clock);
    }

    /** Whether the first start has been completed. */
    public boolean installed() {
        ThreadGuard.check();
        return Files.exists(directory.resolve(Database.FILE_NAME));
    }

    /** To show it already written at login; empty before the first start. */
    public Optional<String> username() {
        ThreadGuard.check();
        return installed() ? Optional.of(guarded(keys::username)) : Optional.empty();
    }

    /** How long until another attempt is evaluated. */
    public Duration retryAfter() {
        ThreadGuard.check();
        return guarded(attempts::remaining);
    }

    /**
     * Prepares the first start and its recovery code. Nothing is written until
     * {@link FirstStart#commit()}, after the code has been confirmed.
     */
    public FirstStart prepareFirstStart(Profile.Doctor doctor, String username,
            char[] password) {
        return prepareFirstStart(doctor, username, password, null);
    }

    /**
     * The same, keeping the code of {@code former}, if any: going back to change the account does
     * not change a code that may already be written down. The former one is left to the caller.
     */
    public FirstStart prepareFirstStart(Profile.Doctor doctor, String username,
            char[] password, FirstStart former) {
        requireNotInstalled();
        String name = username == null ? "" : clean(username);
        if (name.isEmpty() || name.length() > 100) {
            throw new AccessException.NotAccepted("Escriba un nombre de usuario.");
        }
        if (doctor == null || doctor.name() == null || doctor.name().isBlank()
                || doctor.licence() == null || doctor.licence().isBlank()) {
            throw new AccessException.NotAccepted("Faltan el nombre o la cédula profesional.");
        }
        PasswordPolicy.check(password, name, doctor.name());
        return new FirstStart(doctor, name, password.clone(),
                former == null ? RecoveryCode.generate() : former.recoveryCode());
    }

    /** A first start waiting for the recovery code to be confirmed. */
    public final class FirstStart implements AutoCloseable {

        private final Profile.Doctor doctor;
        private final String username;
        private final char[] password;
        private final char[] code;
        private boolean used;

        private FirstStart(Profile.Doctor doctor, String username, char[] password,
                char[] code) {
            this.code = code;
            this.doctor = doctor;
            this.username = username;
            this.password = password;
        }

        /** A copy of the code, to be shown this once. */
        public char[] recoveryCode() {
            requireUnused();
            return code.clone();
        }

        /** Creates the data key, the key file and the database, and logs in. */
        public Session commit() {
            ThreadGuard.check();
            requireUnused();
            requireNotInstalled();
            byte[] dataKey = Crypto.random(Crypto.KEY_LENGTH);
            char[] normalized = RecoveryCode.normalize(code);
            byte[] databaseKey = DataKeys.derive(dataKey, DataKeys.DATABASE);
            try {
                KeyFile.Content content = new KeyFile.Content(1, username,
                        KeyFile.Envelope.seal(KeyFile.PASSWORD, password, dataKey),
                        KeyFile.Envelope.seal(KeyFile.RECOVERY, normalized, dataKey));
                Session session = guarded(() -> {
                    Files.createDirectories(directory);
                    build(databaseKey, content, dataKey);
                    attempts.clear();
                    return open(content.username(), dataKey.clone());
                });
                close();
                return session;
            } finally {
                Arrays.fill(dataKey, (byte) 0);
                Arrays.fill(databaseKey, (byte) 0);
                Arrays.fill(normalized, '\0');
            }
        }

        // The database gets its final name last: until then the first start has not happened.
        private void build(byte[] databaseKey, KeyFile.Content content, byte[] dataKey)
                throws IOException, SQLException {
            Path building = directory.resolve(BUILDING);
            for (String suffix : List.of("", "-wal", "-shm")) {
                Files.deleteIfExists(directory.resolve(BUILDING + suffix));
            }
            try (Database database = Database.create(building, databaseKey)) {
                Clinic clinic = new Clinic(database, clock);
                clinic.account().create(doctor, username);
                clinic.account().access(List.of());
            }
            keys.write(content, dataKey);
            Files.move(building, directory.resolve(Database.FILE_NAME),
                    StandardCopyOption.ATOMIC_MOVE);
        }

        private void requireUnused() {
            if (used) {
                throw new IllegalStateException("Already used");
            }
        }

        /** Wipes the secrets; needed only if the first start is abandoned. */
        @Override
        public void close() {
            used = true;
            Arrays.fill(password, '\0');
            Arrays.fill(code, '\0');
        }
    }

    /** Why a password would not be accepted, to explain it while it is typed. */
    public static Optional<String> passwordProblem(char[] password, String username,
            String doctorName) {
        try {
            PasswordPolicy.check(password, username == null ? "" : username.strip(),
                    doctorName == null ? "" : doctorName);
            return Optional.empty();
        } catch (AccessException.NotAccepted e) {
            return Optional.of(e.getMessage());
        }
    }

    public Session login(String username, char[] password) {
        ThreadGuard.check();
        requireInstalled();
        return guarded(() -> {
            attempts.requireNoWait();
            KeyFile.Unlocked unlocked = keys.unlock(KeyFile.PASSWORD, password);
            // The username is checked after the derivation: both failures take the same.
            boolean known = unlocked != null && username != null
                    && clean(username).equalsIgnoreCase(unlocked.content().username());
            if (!known) {
                if (unlocked != null) {
                    Arrays.fill(unlocked.dataKey(), (byte) 0);
                }
                attempts.failed(true);
                throw new AccessException.WrongCredentials();
            }
            unlocked.repair();
            Session session = open(unlocked.content().username(), unlocked.dataKey());
            enter(session, session.clinic().account()::access);
            return session;
        });
    }

    /** Sets a new password with the recovery code, and logs in (RQ-33). */
    public Session recover(char[] code, char[] newPassword) {
        ThreadGuard.check();
        requireInstalled();
        return guarded(() -> {
            attempts.requireNoWait();
            char[] normalized = code == null ? null : RecoveryCode.normalize(code);
            KeyFile.Unlocked unlocked = normalized == null ? null
                    : keys.unlock(KeyFile.RECOVERY, normalized);
            if (normalized != null) {
                Arrays.fill(normalized, '\0');
            }
            if (unlocked == null) {
                attempts.failed(true);
                throw new AccessException.WrongRecoveryCode();
            }
            unlocked.repair();
            Session session = open(unlocked.content().username(), unlocked.dataKey());
            boolean done = false;
            try {
                PasswordPolicy.check(newPassword, session.username(), session.doctorName());
                KeyFile.Content changed = unlocked.content().with(KeyFile.Envelope.seal(
                        KeyFile.PASSWORD, newPassword, unlocked.dataKey()));
                enter(session, failures -> session.clinic().account()
                        .recovered(failures, () -> session.write(changed)));
                done = true;
                return session;
            } finally {
                if (!done) {
                    session.close();
                }
            }
        });
    }

    /** Writes the access in the audit log and forgets the failures, or closes the session. */
    private void enter(Session session, java.util.function.Consumer<List<Instant>> log)
            throws IOException {
        boolean done = false;
        try {
            log.accept(attempts.pending());
            attempts.clear();
            done = true;
        } finally {
            if (!done) {
                session.close();
            }
        }
    }

    /** Takes over the data key, which the session wipes when it is closed. */
    private Session open(String username, byte[] dataKey) throws IOException, SQLException {
        byte[] databaseKey = DataKeys.derive(dataKey, DataKeys.DATABASE);
        boolean opened = false;
        try {
            Database database =
                    Database.open(directory.resolve(Database.FILE_NAME), databaseKey);
            opened = true;
            return new Session(database, new Clinic(database, clock), keys, attempts, username,
                    dataKey);
        } finally {
            Arrays.fill(databaseKey, (byte) 0);
            if (!opened) {
                Arrays.fill(dataKey, (byte) 0);
            }
        }
    }

    private void requireInstalled() {
        if (!installed()) {
            throw new AccessException.NotAvailable("Primero hay que crear la cuenta.");
        }
    }

    private void requireNotInstalled() {
        if (installed()) {
            throw new AccessException.NotAvailable("La cuenta ya existe.");
        }
    }

    private static String clean(String username) {
        return Normalizer.normalize(username, Normalizer.Form.NFC).strip();
    }

    @FunctionalInterface
    interface Task<T> {
        T run() throws IOException, SQLException;
    }

    /** File and database failures become a fixed message; only class and code are logged. */
    static <T> T guarded(Task<T> task) {
        try {
            return task.run();
        } catch (IOException | UncheckedIOException | SQLException | ClinicException e) {
            AppLog.failure(LOG, "Access operation failed", e);
            throw new AccessException("No se pudo terminar. Intente de nuevo y, si vuelve"
                    + " a pasar, cierre y abra Sayab.");
        }
    }
}
