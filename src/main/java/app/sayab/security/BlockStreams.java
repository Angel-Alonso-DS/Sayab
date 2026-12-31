package app.sayab.security;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.function.Supplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encryption by blocks, shared by backups and documents. All integers are big-endian.
 *
 * <pre>
 * blocks: flag u8 (1 = last) · length u32 · AES-256-GCM ciphertext and tag
 * </pre>
 *
 * <p>The nonce of a block is 3 zeros, its index (u64) and its flag, so blocks cannot be
 * reordered, repeated or cut off. The given associated data, the header of the file, is
 * authenticated with every block. All blocks but the last hold exactly one block size of
 * plaintext, and nothing may follow the last one. A key must be used for one stream only.
 */
public final class BlockStreams {

    public static final int BLOCK_SIZE = 1 << 20;

    private static final int TAG_LENGTH = 16;

    private BlockStreams() {
    }

    /** Closing the returned stream writes the last block and closes {@code out}. */
    public static OutputStream encrypting(OutputStream out, byte[] key, byte[] aad) {
        return new Encrypting(out, aad.clone(), key);
    }

    /**
     * Only authentic bytes are ever returned. Reading throws what {@code damaged} gives if a
     * block does not authenticate or the sequence of blocks is not complete.
     */
    public static InputStream decrypting(InputStream in, byte[] key, byte[] aad,
            Supplier<? extends IOException> damaged) {
        return new Decrypting(in, aad.clone(), key, damaged);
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
                Arrays.fill(block, (byte) 0);
            }
        }
    }

    private static final class Decrypting extends InputStream {

        private final DataInputStream in;
        private final byte[] aad;
        private final byte[] key;
        private final Supplier<? extends IOException> damaged;
        private byte[] block = new byte[0];
        private int position;
        private long index;
        private boolean ended;

        Decrypting(InputStream in, byte[] aad, byte[] key,
                Supplier<? extends IOException> damaged) {
            this.in = new DataInputStream(in);
            this.aad = aad;
            this.key = key.clone();
            this.damaged = damaged;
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
                    throw damaged.get();
                }
                byte[] sealed = new byte[length];
                in.readFully(sealed);
                Arrays.fill(block, (byte) 0);
                block = crypt(Cipher.DECRYPT_MODE, key, aad, index++, flag == 1, sealed, length);
                position = 0;
                ended = flag == 1;
                if (ended && in.read() >= 0) {
                    throw damaged.get();
                }
            } catch (EOFException e) {
                // The last block is missing.
                throw damaged.get();
            } catch (GeneralSecurityException e) {
                throw damaged.get();
            }
        }

        @Override
        public void close() throws IOException {
            Arrays.fill(key, (byte) 0);
            Arrays.fill(block, (byte) 0);
            in.close();
        }
    }
}
