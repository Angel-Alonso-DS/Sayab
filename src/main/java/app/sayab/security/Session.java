package app.sayab.security;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/** An open database after logging in. Closing it wipes the data key. */
public final class Session implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Session.class.getName());

    private final Database database;
    private final Clinic clinic;
    private final KeyFile keys;
    private final Attempts attempts;
    private final String username;
    private final byte[] dataKey;
    private boolean closed;

    Session(Database database, Clinic clinic, KeyFile keys, Attempts attempts, String username,
            byte[] dataKey) {
        this.database = database;
        this.clinic = clinic;
        this.keys = keys;
        this.attempts = attempts;
        this.username = username;
        this.dataKey = dataKey;
    }

    public Clinic clinic() {
        requireOpen();
        return clinic;
    }

    public String username() {
        return username;
    }

    /** The keys of this installation, for a backup. The caller closes them. */
    public OpenedKeys keys() {
        ThreadGuard.check();
        requireOpen();
        return Access.guarded(() -> new OpenedKeys(keys.current(dataKey), dataKey));
    }

    String doctorName() {
        return clinic.profile().doctor().map(Profile.Doctor::name).orElse("");
    }

    /** For the documents (P5). The caller wipes it. */
    public byte[] documentKey() {
        requireOpen();
        return DataKeys.derive(dataKey, DataKeys.DOCUMENTS);
    }

    /** The key of one document file, from its salt. The caller wipes it. */
    public byte[] documentFileKey(byte[] salt) {
        byte[] documents = documentKey();
        try {
            return Crypto.hkdf(documents, salt,
                    DataKeys.DOCUMENT_FILE.getBytes(StandardCharsets.UTF_8), Crypto.KEY_LENGTH);
        } finally {
            Arrays.fill(documents, (byte) 0);
        }
    }

    /** For the backups (C5). The caller wipes it. */
    public byte[] backupKey() {
        requireOpen();
        return DataKeys.derive(dataKey, DataKeys.BACKUPS);
    }

    byte[] databaseKey() {
        requireOpen();
        return DataKeys.derive(dataKey, DataKeys.DATABASE);
    }

    /**
     * For the lock screen. An unlock is logged as an access (CA-01.4); a failure is logged at
     * once and counts towards the wait.
     *
     * @throws AccessException.WrongCredentials or {@link AccessException.Wait}
     */
    public void verifyPassword(char[] password) {
        ThreadGuard.check();
        requireOpen();
        Access.guarded(() -> {
            unlock(password);
            clinic.account().access(List.of());
            return null;
        });
    }

    /** Wraps the data key again; the database is not encrypted again (design §3). */
    public void changePassword(char[] current, char[] newPassword) {
        ThreadGuard.check();
        requireOpen();
        Access.guarded(() -> {
            KeyFile.Content content = unlock(current);
            PasswordPolicy.check(newPassword, username, doctorName());
            KeyFile.Content changed = content.with(
                    KeyFile.Envelope.seal(KeyFile.PASSWORD, newPassword, dataKey));
            clinic.account().passwordChanged(() -> write(changed));
            return null;
        });
    }

    /**
     * Prepares a new recovery code. The former one stays valid until
     * {@link NewCode#commit()}, after the new one has been confirmed.
     */
    public NewCode prepareRecoveryCode(char[] password) {
        requireOpen();
        Access.guarded(() -> unlock(password));
        return new NewCode(password.clone());
    }

    /** A recovery code waiting to be confirmed. */
    public final class NewCode implements AutoCloseable {

        private final char[] password;
        private final char[] code = RecoveryCode.generate();
        private boolean used;

        private NewCode(char[] password) {
            this.password = password;
        }

        /** A copy of the code, to be shown this once. */
        public char[] recoveryCode() {
            requireUnused();
            return code.clone();
        }

        public void commit() {
            requireUnused();
            requireOpen();
            char[] normalized = RecoveryCode.normalize(code);
            try {
                Access.guarded(() -> {
                    KeyFile.Content changed = unlock(password).with(
                            KeyFile.Envelope.seal(KeyFile.RECOVERY, normalized, dataKey));
                    clinic.account().codeRegenerated(() -> write(changed));
                    return null;
                });
                close();
            } finally {
                Arrays.fill(normalized, '\0');
            }
        }

        private void requireUnused() {
            if (used) {
                throw new IllegalStateException("Already used");
            }
        }

        @Override
        public void close() {
            used = true;
            Arrays.fill(password, '\0');
            Arrays.fill(code, '\0');
        }
    }

    /** The key file, if the password opens it. */
    private KeyFile.Content unlock(char[] password) throws IOException {
        attempts.requireNoWait();
        KeyFile.Unlocked unlocked = keys.unlock(KeyFile.PASSWORD, password);
        if (unlocked == null) {
            attempts.failed(false);
            clinic.account().failedAccess();
            throw new AccessException.WrongCredentials();
        }
        Arrays.fill(unlocked.dataKey(), (byte) 0);
        unlocked.repair();
        attempts.clear();
        return unlocked.content();
    }

    /** Called inside the transaction of the audit row. */
    void write(KeyFile.Content content) {
        try {
            keys.write(content, dataKey);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void close() {
        ThreadGuard.check();
        if (closed) {
            return;
        }
        closed = true;
        Arrays.fill(dataKey, (byte) 0);
        try {
            database.close();
        } catch (SQLException e) {
            AppLog.failure(LOG, "Database could not be closed", e);
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The session is closed");
        }
    }
}
