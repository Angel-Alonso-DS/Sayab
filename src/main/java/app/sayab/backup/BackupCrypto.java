package app.sayab.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.CipherOutputStream;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encryption envelope of a backup file, all integers big-endian:
 *
 * <pre>
 * magic "SAYABBAK" (8) | format version (2) | PBKDF2 iterations (4) | salt (16) | nonce (12)
 * | AES-256-GCM ciphertext and tag
 * </pre>
 *
 * The whole header is authenticated as additional data.
 */
final class BackupCrypto {

    static final int ITERATIONS = 600_000;
    static final int HEADER_LENGTH = 42;

    // Upper bound so that a tampered header cannot stall key derivation.
    private static final int MAX_ITERATIONS = 2_000_000;
    private static final byte[] MAGIC = {'S', 'A', 'Y', 'A', 'B', 'B', 'A', 'K'};
    private static final short FORMAT_VERSION = 1;
    private static final int SALT_LENGTH = 16;
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private BackupCrypto() {
    }

    /** Writes the header to {@code out} and returns a stream that encrypts into it. */
    static OutputStream encrypting(OutputStream out, char[] password) throws IOException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_LENGTH];
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(salt);
        random.nextBytes(nonce);
        byte[] header = ByteBuffer.allocate(HEADER_LENGTH)
                .put(MAGIC).putShort(FORMAT_VERSION).putInt(ITERATIONS).put(salt).put(nonce)
                .array();
        Cipher cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, nonce, ITERATIONS, header);
        out.write(header);
        return new CipherOutputStream(out, cipher);
    }

    /**
     * Decrypts a whole backup file in memory. No plaintext is returned unless the header and the
     * content are authentic.
     */
    static byte[] decrypt(byte[] file, char[] password) throws BackupException {
        if (file.length < HEADER_LENGTH + TAG_BITS / 8) {
            throw new BackupException("Not a backup file");
        }
        ByteBuffer header = ByteBuffer.wrap(file, 0, HEADER_LENGTH);
        byte[] magic = new byte[MAGIC.length];
        header.get(magic);
        if (!Arrays.equals(magic, MAGIC)) {
            throw new BackupException("Not a backup file");
        }
        if (header.getShort() != FORMAT_VERSION) {
            throw new BackupException("Unsupported backup format version");
        }
        int iterations = header.getInt();
        if (iterations < ITERATIONS || iterations > MAX_ITERATIONS) {
            throw new BackupException("Invalid backup header");
        }
        byte[] salt = new byte[SALT_LENGTH];
        byte[] nonce = new byte[NONCE_LENGTH];
        header.get(salt).get(nonce);
        Cipher cipher = cipher(Cipher.DECRYPT_MODE, password, salt, nonce, iterations,
                Arrays.copyOf(file, HEADER_LENGTH));
        try {
            return cipher.doFinal(file, HEADER_LENGTH, file.length - HEADER_LENGTH);
        } catch (AEADBadTagException e) {
            throw new BackupException("Wrong password or altered backup", e);
        } catch (GeneralSecurityException e) {
            throw new BackupException("Backup could not be decrypted", e);
        }
    }

    private static Cipher cipher(int mode, char[] password, byte[] salt, byte[] nonce,
            int iterations, byte[] header) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        byte[] keyBytes = null;
        try {
            keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            SecretKey key = new SecretKeySpec(keyBytes, "AES");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(header);
            return cipher;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Required algorithm not available", e);
        } finally {
            spec.clearPassword();
            if (keyBytes != null) {
                Arrays.fill(keyBytes, (byte) 0);
            }
        }
    }
}
