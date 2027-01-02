package app.sayab.backup;

import app.sayab.security.BlockStreams;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;

/**
 * The {@code .sayabbak} file, versions 2 and 3, which differ only in what their ZIP holds. All integers are big-endian.
 *
 * <pre>
 * header: "SAYABBAK" (8) · version u16 = 2 or 3 · created i64 (epoch ms) · schema version u16
 *         block size u32 = 1048576 · salt (32) · key file length u32 · copy of sayab.keys
 * </pre>
 *
 * <p>The blocks that follow are those of {@link BlockStreams}, with the key of the file (see
 * {@code OpenedKeys.backupFileKey}) and the whole header as associated data.
 */
final class BackupFormat {

    static final int SALT_LENGTH = 32;

    private static final byte[] MAGIC = "SAYABBAK".getBytes(StandardCharsets.US_ASCII);
    /** With the documents inside. It is still read. */
    static final int WITH_DOCUMENTS = 2;
    /** Without them: they are copied once, beside the backups (D-054). It is what is written. */
    static final int VERSION = 3;
    private static final int FIXED_LENGTH = 8 + 2 + 8 + 2 + 4 + SALT_LENGTH + 4;
    private static final int MAX_KEY_FILE = 64 * 1024;

    /** The clear part of a file. Nothing in it is authenticated until a block is read. */
    record Header(int version, Instant created, int schemaVersion, byte[] salt,
            byte[] keyFile) {

        static Header of(Instant created, int schemaVersion, byte[] keyFile) {
            byte[] salt = new byte[SALT_LENGTH];
            new SecureRandom().nextBytes(salt);
            return new Header(VERSION, created, schemaVersion, salt, keyFile);
        }

        byte[] encode() {
            return ByteBuffer.allocate(FIXED_LENGTH + keyFile.length)
                    .put(MAGIC).putShort((short) version).putLong(created.toEpochMilli())
                    .putShort((short) schemaVersion).putInt(BlockStreams.BLOCK_SIZE).put(salt)
                    .putInt(keyFile.length).put(keyFile).array();
        }

        /** Reads the header and leaves the stream at the first block. */
        static Header read(InputStream in) throws IOException {
            DataInputStream data = new DataInputStream(in);
            try {
                byte[] magic = data.readNBytes(MAGIC.length);
                int version = Arrays.equals(magic, MAGIC) ? data.readShort() : 0;
                if (version != WITH_DOCUMENTS && version != VERSION) {
                    throw new BackupException("El archivo no es un respaldo de Sayab.");
                }
                Instant created = Instant.ofEpochMilli(data.readLong());
                int schemaVersion = data.readUnsignedShort();
                int blockSize = data.readInt();
                byte[] salt = new byte[SALT_LENGTH];
                data.readFully(salt);
                int length = data.readInt();
                if (blockSize != BlockStreams.BLOCK_SIZE || length <= 0 || length > MAX_KEY_FILE) {
                    throw BackupException.damaged();
                }
                byte[] keyFile = new byte[length];
                data.readFully(keyFile);
                return new Header(version, created, schemaVersion, salt, keyFile);
            } catch (EOFException e) {
                throw BackupException.damaged();
            }
        }
    }

    private BackupFormat() {
    }

    /** Writes the header and returns the stream that encrypts into blocks. */
    static OutputStream encrypting(OutputStream out, Header header, byte[] key)
            throws IOException {
        byte[] aad = header.encode();
        out.write(aad);
        return BlockStreams.encrypting(out, key, aad);
    }

    /** Decrypts the blocks that follow the header. Only authentic bytes are ever returned. */
    static InputStream decrypting(InputStream blocks, Header header, byte[] key) {
        return BlockStreams.decrypting(blocks, key, header.encode(), BackupException::damaged);
    }
}
