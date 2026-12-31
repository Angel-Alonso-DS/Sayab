package app.sayab.security;

import app.sayab.AppLog;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;

/**
 * {@code sayab.keys}: the data key, only wrapped, in one envelope for the password and another
 * for the recovery code. Two identical copies are kept. Format, big-endian:
 *
 * <pre>
 * "SAYABKEY" (8) · version u16 = 1 · generation u64 · username length u16 · username (UTF-8)
 * 2 envelopes: type u8 (1 password, 2 code) · iterations u32 · salt (16) · nonce (12)
 *              · data key in AES-256-GCM (32 + 16 of tag)
 * HMAC-SHA256 of all the above (32) · SHA-256 of all the above (32)
 * </pre>
 *
 * <p>The additional authenticated data of an envelope are the magic, the version and its own
 * type, iterations, salt and nonce, so that one can be replaced without the secret of the
 * other. The HMAC, with a key derived from the data key, covers the whole file and is checked
 * once unlocked. The SHA-256 tells a damaged copy apart without any secret.
 */
final class KeyFile {

    static final String NAME = "sayab.keys";
    static final String COPY_NAME = "sayab.keys.2";
    static final int PASSWORD = 1;
    static final int RECOVERY = 2;
    static final int ITERATIONS = 600_000;

    private static final int MAX_ITERATIONS = 10_000_000;
    private static final byte[] MAGIC = "SAYABKEY".getBytes(StandardCharsets.US_ASCII);
    private static final short VERSION = 1;
    private static final int SALT_LENGTH = 16;
    private static final int NONCE_LENGTH = 12;
    private static final int SEALED_LENGTH = Crypto.KEY_LENGTH + 16;
    private static final int MAC_LENGTH = 32;
    private static final Logger LOG = Logger.getLogger(KeyFile.class.getName());

    record Envelope(int type, int iterations, byte[] salt, byte[] nonce, byte[] sealed) {

        static Envelope seal(int type, char[] secret, byte[] dataKey) {
            byte[] salt = Crypto.random(SALT_LENGTH);
            byte[] nonce = Crypto.random(NONCE_LENGTH);
            byte[] key = Crypto.pbkdf2(secret, salt, ITERATIONS);
            try {
                return new Envelope(type, ITERATIONS, salt, nonce, Crypto.seal(key, nonce,
                        aad(type, ITERATIONS, salt, nonce), dataKey));
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }

        byte[] open(char[] secret) {
            byte[] key = Crypto.pbkdf2(secret, salt, iterations);
            try {
                return Crypto.unseal(key, nonce, aad(type, iterations, salt, nonce), sealed);
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }

        private static byte[] aad(int type, int iterations, byte[] salt, byte[] nonce) {
            return ByteBuffer.allocate(MAGIC.length + 2 + 1 + 4 + salt.length + nonce.length)
                    .put(MAGIC).putShort(VERSION).put((byte) type).putInt(iterations)
                    .put(salt).put(nonce).array();
        }
    }

    record Content(long generation, String username, Envelope password, Envelope recovery) {

        /** The next generation, with one envelope replaced. */
        Content with(Envelope envelope) {
            return new Content(generation + 1, username,
                    envelope.type() == PASSWORD ? envelope : password,
                    envelope.type() == RECOVERY ? envelope : recovery);
        }

        byte[] encode(byte[] dataKey) {
            byte[] name = username.getBytes(StandardCharsets.UTF_8);
            ByteBuffer buffer = ByteBuffer.allocate(MAGIC.length + 2 + 8 + 2 + name.length
                    + 2 * (1 + 4 + SALT_LENGTH + NONCE_LENGTH + SEALED_LENGTH));
            buffer.put(MAGIC).putShort(VERSION).putLong(generation)
                    .putShort((short) name.length).put(name);
            for (Envelope envelope : List.of(password, recovery)) {
                buffer.put((byte) envelope.type()).putInt(envelope.iterations())
                        .put(envelope.salt()).put(envelope.nonce()).put(envelope.sealed());
            }
            byte[] signed = buffer.array();
            byte[] macKey = DataKeys.derive(dataKey, DataKeys.KEY_FILE);
            byte[] body = Arrays.copyOf(signed, signed.length + MAC_LENGTH);
            System.arraycopy(Crypto.hmac(macKey, signed), 0, body, signed.length, MAC_LENGTH);
            Arrays.fill(macKey, (byte) 0);
            return AtomicFile.withChecksum(body);
        }
    }

    /** A copy whose checksum and structure are right. Nothing in it is authenticated yet. */
    private record Candidate(byte[] bytes, Content content, byte[] signed, byte[] mac) {

        static Candidate parse(byte[] bytes) {
            byte[] body = AtomicFile.body(bytes);
            if (body == null || body.length < MAC_LENGTH) {
                return null;
            }
            byte[] signed = Arrays.copyOf(body, body.length - MAC_LENGTH);
            byte[] mac = Arrays.copyOfRange(body, signed.length, body.length);
            try {
                ByteBuffer buffer = ByteBuffer.wrap(signed);
                if (!Arrays.equals(read(buffer, MAGIC.length), MAGIC)
                        || buffer.getShort() != VERSION) {
                    return null;
                }
                long generation = buffer.getLong();
                String username = new String(
                        read(buffer, Short.toUnsignedInt(buffer.getShort())),
                        StandardCharsets.UTF_8);
                Envelope password = envelope(buffer);
                Envelope recovery = envelope(buffer);
                if (buffer.hasRemaining() || password == null || recovery == null
                        || password.type() != PASSWORD || recovery.type() != RECOVERY) {
                    return null;
                }
                return new Candidate(bytes,
                        new Content(generation, username, password, recovery), signed, mac);
            } catch (BufferUnderflowException e) {
                return null;
            }
        }

        private static Envelope envelope(ByteBuffer buffer) {
            int type = buffer.get();
            int iterations = buffer.getInt();
            // Bounded, so that an altered file cannot weaken the derivation or stall it.
            if (iterations < ITERATIONS || iterations > MAX_ITERATIONS) {
                return null;
            }
            return new Envelope(type, iterations, read(buffer, SALT_LENGTH),
                    read(buffer, NONCE_LENGTH), read(buffer, SEALED_LENGTH));
        }

        private static byte[] read(ByteBuffer buffer, int length) {
            byte[] bytes = new byte[length];
            buffer.get(bytes);
            return bytes;
        }

        boolean authentic(byte[] dataKey) {
            byte[] macKey = DataKeys.derive(dataKey, DataKeys.KEY_FILE);
            try {
                return MessageDigest.isEqual(mac, Crypto.hmac(macKey, signed));
            } finally {
                Arrays.fill(macKey, (byte) 0);
            }
        }
    }

    /** An authenticated key file. The caller wipes the data key. */
    record Unlocked(KeyFile file, Content content, byte[] bytes, byte[] dataKey) {

        /** Makes both copies equal to the one that was used. A failure does not lock out. */
        void repair() {
            for (Path path : List.of(file.main, file.copy)) {
                try {
                    if (!Files.isRegularFile(path)
                            || !Arrays.equals(Files.readAllBytes(path), bytes)) {
                        AtomicFile.write(path, bytes);
                        LOG.warning("Key file repaired");
                    }
                } catch (IOException e) {
                    AppLog.failure(LOG, "Key file could not be repaired", e);
                }
            }
        }
    }

    private final Path main;
    private final Path copy;

    private KeyFile(Path directory) {
        this.main = directory.resolve(NAME);
        this.copy = directory.resolve(COPY_NAME);
    }

    static KeyFile in(Path directory) {
        return new KeyFile(directory);
    }

    boolean exists() {
        return Files.exists(main) || Files.exists(copy);
    }

    /** The username of the newest intact copy. It is not authenticated until unlocked. */
    String username() throws IOException {
        return candidates().getFirst().content().username();
    }

    /**
     * Opens the envelope of that type with the secret and checks the whole file. Returns null if
     * the secret does not open it. An older copy is only used when the newer one was altered,
     * never because the secret does not match the newer one: otherwise a password that has been
     * changed would still be accepted after an interrupted write.
     */
    Unlocked unlock(int type, char[] secret) throws IOException {
        List<Candidate> candidates = candidates();
        long refused = -1;
        boolean altered = false;
        for (Candidate candidate : candidates) {
            if (candidate.content().generation() < refused) {
                break;
            }
            Envelope envelope = type == PASSWORD ? candidate.content().password()
                    : candidate.content().recovery();
            byte[] dataKey = envelope.open(secret);
            if (dataKey == null) {
                refused = candidate.content().generation();
            } else if (candidate.authentic(dataKey)) {
                return new Unlocked(this, candidate.content(), candidate.bytes(), dataKey);
            } else {
                altered = true;
                Arrays.fill(dataKey, (byte) 0);
            }
        }
        if (altered) {
            throw new AccessException.KeyFileDamaged();
        }
        return null;
    }

    /**
     * The data key of the content of a key file, or null if the secret does not open it.
     *
     * @throws AccessException.KeyFileDamaged if it is not intact and authentic
     */
    static byte[] open(byte[] bytes, int type, char[] secret) {
        Candidate candidate = Candidate.parse(bytes);
        if (candidate == null) {
            throw new AccessException.KeyFileDamaged();
        }
        byte[] dataKey = (type == PASSWORD ? candidate.content().password()
                : candidate.content().recovery()).open(secret);
        if (dataKey != null && !candidate.authentic(dataKey)) {
            Arrays.fill(dataKey, (byte) 0);
            throw new AccessException.KeyFileDamaged();
        }
        return dataKey;
    }

    static boolean authentic(byte[] bytes, byte[] dataKey) {
        Candidate candidate = Candidate.parse(bytes);
        return candidate != null && candidate.authentic(dataKey);
    }

    /** The content of the newest copy that belongs to the data key. */
    byte[] current(byte[] dataKey) throws IOException {
        for (Candidate candidate : candidates()) {
            if (candidate.authentic(dataKey)) {
                return candidate.bytes();
            }
        }
        throw new AccessException.KeyFileDamaged();
    }

    /** Intact copies, the newest first, without repetitions. */
    private List<Candidate> candidates() throws IOException {
        List<Candidate> candidates = new ArrayList<>();
        for (Path path : List.of(main, copy)) {
            if (Files.isRegularFile(path)) {
                Candidate candidate = Candidate.parse(Files.readAllBytes(path));
                if (candidate != null && candidates.stream()
                        .noneMatch(c -> Arrays.equals(c.bytes(), candidate.bytes()))) {
                    candidates.add(candidate);
                }
            }
        }
        if (candidates.isEmpty()) {
            throw new AccessException.KeyFileDamaged();
        }
        candidates.sort((a, b) -> Long.compare(
                b.content().generation(), a.content().generation()));
        return candidates;
    }

    /**
     * Writes both copies. Once the first one is written the change has happened, so a failure
     * on the second is only logged: the next unlock repairs it.
     */
    void write(Content content, byte[] dataKey) throws IOException {
        byte[] bytes = content.encode(dataKey);
        AtomicFile.write(main, bytes);
        try {
            AtomicFile.write(copy, bytes);
        } catch (IOException e) {
            AppLog.failure(LOG, "Second key file not written", e);
        }
    }
}
