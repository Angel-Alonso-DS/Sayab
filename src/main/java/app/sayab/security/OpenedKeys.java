package app.sayab.security;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * An opened key file, for the backups: the one of the session, or the copy inside a backup.
 * Closing it wipes the data key. Opening one here neither counts failed attempts nor logs.
 */
public final class OpenedKeys implements AutoCloseable {

    private static final byte[] FILE_LABEL =
            "sayab:v2:backup-file".getBytes(StandardCharsets.US_ASCII);

    private final byte[] keyFile;
    private final byte[] dataKey;
    private boolean closed;

    OpenedKeys(byte[] keyFile, byte[] dataKey) {
        this.keyFile = keyFile.clone();
        this.dataKey = dataKey.clone();
    }

    /** Empty if the password does not open it. */
    public static Optional<OpenedKeys> withPassword(byte[] keyFile, char[] password) {
        return open(keyFile, KeyFile.PASSWORD, password);
    }

    /** Empty if the code, typed in any of the accepted ways, does not open it. */
    public static Optional<OpenedKeys> withRecoveryCode(byte[] keyFile, char[] code) {
        char[] normalized = RecoveryCode.normalize(code);
        if (normalized == null) {
            return Optional.empty();
        }
        try {
            return open(keyFile, KeyFile.RECOVERY, normalized);
        } finally {
            Arrays.fill(normalized, '\0');
        }
    }

    private static Optional<OpenedKeys> open(byte[] keyFile, int type, char[] secret) {
        byte[] dataKey = KeyFile.open(keyFile, type, secret);
        if (dataKey == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new OpenedKeys(keyFile, dataKey));
        } finally {
            Arrays.fill(dataKey, (byte) 0);
        }
    }

    /** The content of the key file. */
    public byte[] keyFile() {
        return keyFile.clone();
    }

    /** Whether another key file was written with the same data key: the same installation. */
    public boolean sameInstallation(byte[] otherKeyFile) {
        requireOpen();
        return KeyFile.authentic(otherKeyFile, dataKey);
    }

    public byte[] databaseKey() {
        requireOpen();
        return DataKeys.derive(dataKey, DataKeys.DATABASE);
    }

    /** The key of one backup file, from the backup key and the salt of that file. */
    public byte[] backupFileKey(byte[] salt) {
        requireOpen();
        byte[] backupKey = DataKeys.derive(dataKey, DataKeys.BACKUPS);
        try {
            return Crypto.hkdf(backupKey, salt, FILE_LABEL, Crypto.KEY_LENGTH);
        } finally {
            Arrays.fill(backupKey, (byte) 0);
        }
    }

    /** The key of one document file, from its salt. The caller wipes it. */
    public byte[] documentFileKey(byte[] salt) {
        requireOpen();
        byte[] documents = DataKeys.derive(dataKey, DataKeys.DOCUMENTS);
        try {
            return Crypto.hkdf(documents, salt,
                    DataKeys.DOCUMENT_FILE.getBytes(StandardCharsets.UTF_8), Crypto.KEY_LENGTH);
        } finally {
            Arrays.fill(documents, (byte) 0);
        }
    }

    @Override
    public void close() {
        closed = true;
        Arrays.fill(dataKey, (byte) 0);
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The keys are closed");
        }
    }
}
