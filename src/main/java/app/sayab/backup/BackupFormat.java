package app.sayab.backup;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The {@code .sayabbak} version 2 file. All integers are big-endian.
 *
 * <pre>
 * header: "SAYABBAK" (8) · version u16 = 2 · created i64 (epoch ms) · schema version u16
 *         block size u32 = 1048576 · salt (32) · key file length u32 · copy of sayab.keys
 * blocks: flag u8 (1 = last) · length u32 · AES-256-GCM ciphertext and tag
 * </pre>
 *
 * <p>The key is that of the file: see {@code OpenedKeys.backupFileKey}. The nonce of a block is
 * 3 zeros, its index (u64) and its flag, so blocks cannot be reordered, repeated or cut off.
 * The whole header is authenticated with every block. All blocks but the last hold exactly one
 * block size of plaintext, and nothing may follow the last one.
 */
final class BackupFormat {

    static final int BLOCK_SIZE = 1 << 20;
    static final int SALT_LENGTH = 32;

    private static final byte[] MAGIC = "SAYABBAK".getBytes(StandardCharsets.US_ASCII);
    private static final short VERSION = 2;
    private static final int FIXED_LENGTH = 8 + 2 + 8 + 2 + 4 + SALT_LENGTH + 4;
    private static final int MAX_KEY_FILE = 64 * 1024;
    private static final int TAG_LENGTH = 16;

    /** The clear part of a file. Nothing in it is authenticated until a block is read. */
    record Header(Instant created, int schemaVersion, byte[] salt, byte[] keyFile) {

        static Header of(Instant created, int schemaVersion, byte[] keyFile) {
            byte[] salt = new byte[SALT_LENGTH];
            new SecureRandom().nextBytes(salt);
            return new Header(created, schemaVersion, salt, keyFile);
        }

        byte[] encode() {
            return ByteBuffer.allocate(FIXED_LENGTH + keyFile.length)
                    .put(MAGIC).putShort(VERSION).putLong(created.toEpochMilli())
                    .putShort((short) schemaVersion).putInt(BLOCK_SIZE).put(salt)
                    .putInt(keyFile.length).put(keyFile).array();
        }

        /** Reads the header and leaves the stream at the first block. */
        static Header read(InputStream in) throws IOException {
            DataInputStream data = new DataInputStream(in);
            try {
                byte[] magic = data.readNBytes(MAGIC.length);
                if (!Arrays.equals(magic, MAGIC) || data.readShort() != VERSION) {
                    throw new BackupException("El archivo no es un respaldo de Sayab.");
                }
                Instant created = Instant.ofEpochMilli(data.readLong());
                int schemaVersion = data.readUnsignedShort();
                int blockSize = data.readInt();
                byte[] salt = new byte[SALT_LENGTH];
                data.readFully(salt);
                int length = data.readInt();
                if (blockSize != BLOCK_SIZE || length <= 0 || length > MAX_KEY_FILE) {
                    throw BackupException.damaged();
                }
                byte[] keyFile = new byte[length];
                data.readFully(keyFile);
                return new Header(created, schemaVersion, salt, keyFile);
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
        return new Encrypting(out, aad, key);
    }

    /** Decrypts the blocks that follow the header. Only authentic bytes are ever returned. */
    static InputStream decrypting(InputStream blocks, Header header, byte[] key) {
        return new Decrypting(blocks, header.encode(), key);
    }

    private static byte[] crypt(int mode, byte[] key, byte[] aad, long index, boolean last,
            byte[] input, int length) throws GeneralSecurityException {
        byte[] nonce = ByteBuffer.allocate(12).position(3).putLong(index)
                .put((byte) (last ? 1 : 0)).array();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_LENGTH * 8, nonce));
        cipher.updateAAD(aad);
        return cipher.doFinal(input, 0, length);
    }

    /** Closing it writes the last block and closes the file stream. */
    private static final class Encrypting extends OutputStream {

        private final OutputStream out;
        private final byte[] aad;
        private final byte[] key;
        private final byte[] block = new byte[BLOCK_SIZE];
        private int length;
        private long index;
        private boolean closed;

        Encrypting(OutputStream out, byte[] aad, byte[] key) {
            this.out = out;
            this.aad = aad;
            this.key = key.clone();
        }

        @Override
        public void write(int value) throws IOException {
            write(new byte[] {(byte) value}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int count) throws IOException {
            while (count > 0) {
                // A full block is only written once it is known not to be the last one.
                if (length == BLOCK_SIZE) {
                    emit(false);
                }
                int copied = Math.min(count, BLOCK_SIZE - length);
                System.arraycopy(bytes, offset, block, length, copied);
                length += copied;
                offset += copied;
                count -= copied;
            }
        }

        private void emit(boolean last) throws IOException {
            try {
                byte[] sealed =
                        crypt(Cipher.ENCRYPT_MODE, key, aad, index, last, block, length);
                out.write(last ? 1 : 0);
                out.write(ByteBuffer.allocate(4).putInt(sealed.length).array());
                out.write(sealed);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
            index++;
            length = 0;
        }

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try (out) {
                emit(true);
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }
    }

    private static final class Decrypting extends InputStream {

        private final DataInputStream in;
        private final byte[] aad;
        private final byte[] key;
        private byte[] block = new byte[0];
        private int position;
        private long index;
        private boolean ended;

        Decrypting(InputStream in, byte[] aad, byte[] key) {
            this.in = new DataInputStream(in);
            this.aad = aad;
            this.key = key.clone();
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] bytes, int offset, int count) throws IOException {
            if (count == 0) {
                return 0;
            }
            while (position == block.length) {
                if (ended) {
                    return -1;
                }
                next();
            }
            int copied = Math.min(count, block.length - position);
            System.arraycopy(block, position, bytes, offset, copied);
            position += copied;
            return copied;
        }

        private void next() throws IOException {
            try {
                int flag = in.readUnsignedByte();
                int length = in.readInt();
                if (flag > 1 || length < TAG_LENGTH || length > BLOCK_SIZE + TAG_LENGTH
                        || (flag == 0 && length != BLOCK_SIZE + TAG_LENGTH)) {
                    throw BackupException.damaged();
                }
                byte[] sealed = new byte[length];
                in.readFully(sealed);
                block = crypt(Cipher.DECRYPT_MODE, key, aad, index++, flag == 1, sealed, length);
                position = 0;
                ended = flag == 1;
                if (ended && in.read() >= 0) {
                    throw BackupException.damaged();
                }
            } catch (EOFException e) {
                // The last block is missing.
                throw BackupException.damaged();
            } catch (GeneralSecurityException e) {
                throw BackupException.damaged();
            }
        }

        @Override
        public void close() throws IOException {
            Arrays.fill(key, (byte) 0);
            in.close();
        }
    }
}
