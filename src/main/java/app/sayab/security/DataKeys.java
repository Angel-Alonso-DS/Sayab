package app.sayab.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

/** The keys derived from the data key, one per use (design §3). */
public final class DataKeys {

    static final String DATABASE = "sayab:v1:database";
    static final String DOCUMENTS = "sayab:v1:documents";
    static final String BACKUPS = "sayab:v1:backups";
    static final String KEY_FILE = "sayab:v1:keys-file";

    private DataKeys() {
    }

    static byte[] derive(byte[] dataKey, String label) {
        return Crypto.hkdf(dataKey, new byte[0], label.getBytes(StandardCharsets.US_ASCII),
                Crypto.KEY_LENGTH);
    }

    /**
     * The database key of a data directory, from its key file and the password, repairing a
     * damaged copy of the file. For the backup, which works with the application closed: it
     * neither counts failed attempts nor logs. Empty if the password does not open the file.
     *
     * @throws AccessException.KeyFileDamaged if there is no usable copy of the file
     */
    public static Optional<byte[]> databaseKey(Path dataDirectory, char[] password)
            throws IOException {
        KeyFile.Unlocked unlocked =
                KeyFile.in(dataDirectory).unlock(KeyFile.PASSWORD, password);
        if (unlocked == null) {
            return Optional.empty();
        }
        try {
            unlocked.repair();
            return Optional.of(derive(unlocked.dataKey(), DATABASE));
        } finally {
            Arrays.fill(unlocked.dataKey(), (byte) 0);
        }
    }
}
