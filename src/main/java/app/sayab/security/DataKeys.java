package app.sayab.security;

import java.nio.charset.StandardCharsets;

/** The keys derived from the data key, one per use (design §3). */
final class DataKeys {

    static final String DATABASE = "sayab:v1:database";
    static final String DOCUMENTS = "sayab:v1:documents";
    static final String BACKUPS = "sayab:v1:backups";
    static final String KEY_FILE = "sayab:v1:keys-file";
    static final String DOCUMENT_FILE = "sayab:v1:document-file";

    private DataKeys() {
    }

    static byte[] derive(byte[] dataKey, String label) {
        return Crypto.hkdf(dataKey, new byte[0], label.getBytes(StandardCharsets.US_ASCII),
                Crypto.KEY_LENGTH);
    }
}
