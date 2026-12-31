package app.sayab.security;

import java.io.IOException;
import java.nio.file.Path;

/** A key file for tests that build the database themselves. */
public final class TestKeys {

    private TestKeys() {
    }

    /** Writes both copies for a new data key and returns the database key. */
    public static byte[] install(Path directory, char[] password) throws IOException {
        byte[] dataKey = Crypto.random(Crypto.KEY_LENGTH);
        KeyFile.in(directory).write(new KeyFile.Content(1, "usuaria",
                KeyFile.Envelope.seal(KeyFile.PASSWORD, password, dataKey),
                KeyFile.Envelope.seal(KeyFile.RECOVERY, RecoveryCode.generate(), dataKey)),
                dataKey);
        return DataKeys.derive(dataKey, DataKeys.DATABASE);
    }
}
