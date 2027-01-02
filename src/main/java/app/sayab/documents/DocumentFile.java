package app.sayab.documents;

import app.sayab.security.BlockStreams;
import app.sayab.security.Session;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * The {@code .sayabdoc} version 1 file. All integers are big-endian.
 *
 * <pre>
 * header: "SAYABDOC" (8) · version u16 = 1 · block size u32 = 1048576 · salt (32)
 *         identifier (16)
 * </pre>
 *
 * <p>The blocks that follow are those of {@link BlockStreams}, with a key of the file alone and
 * the whole header as associated data. The file is named after its identifier, so one document
 * put in the place of another is detected.
 */
final class DocumentFile {

    static final Pattern NAME = Pattern.compile("[0-9a-f]{32}\\.sayabdoc");
    static final String EXTENSION = ".sayabdoc";
    static final String PART = ".part";

    private static final byte[] MAGIC = "SAYABDOC".getBytes(StandardCharsets.US_ASCII);
    private static final short VERSION = 1;
    private static final int SALT_LENGTH = 32;
    private static final int ID_LENGTH = 16;
    static final int HEADER_LENGTH = 8 + 2 + 4 + SALT_LENGTH + ID_LENGTH;

    private DocumentFile() {
    }

    /** The name of the new file and the SHA-256 of its plaintext in lower-case hexadecimal. */
    record Written(String name, String hash) {
    }

    /** Encrypts into a new file of the folder, which only gets its name once on the disk. */
    static Written write(Path folder, byte[] content, Session session) throws IOException {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[SALT_LENGTH];
        byte[] identifier = new byte[ID_LENGTH];
        random.nextBytes(salt);
        random.nextBytes(identifier);
        byte[] header = header(salt, identifier);
        String name = HexFormat.of().formatHex(identifier) + EXTENSION;
        Path part = folder.resolve(name + PART);
        MessageDigest digest = sha256();
        byte[] key = session.documentFileKey(salt);
        boolean done = false;
        try {
            try (OutputStream file = new BufferedOutputStream(
                    Files.newOutputStream(part, StandardOpenOption.CREATE_NEW))) {
                file.write(header);
                try (OutputStream out = BlockStreams.encrypting(file, key, header)) {
                    for (int at = 0; at < content.length; at += BlockStreams.BLOCK_SIZE) {
                        int length = Math.min(BlockStreams.BLOCK_SIZE, content.length - at);
                        digest.update(content, at, length);
                        out.write(content, at, length);
                    }
                }
            }
            try (FileChannel channel = FileChannel.open(part, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            // The name is random: nothing can be in its place.
            Files.move(part, folder.resolve(name));
            done = true;
        } finally {
            Arrays.fill(key, (byte) 0);
            if (!done) {
                Files.deleteIfExists(part);
            }
        }
        return new Written(name, HexFormat.of().formatHex(digest.digest()));
    }

    /**
     * The whole plaintext, only if every block authenticates and the hash is the expected one.
     */
    static byte[] read(Path file, Session session, String expectedHash, int maxSize)
            throws IOException, DocumentException {
        byte[] content = null;
        boolean verified = false;
        try (InputStream plain = open(file, file.getFileName().toString(),
                session::documentFileKey)) {
            content = plain.readNBytes(maxSize + 1);
            if (content.length > maxSize || !HexFormat.of()
                    .formatHex(sha256().digest(content)).equals(expectedHash)) {
                throw DocumentException.damaged();
            }
            verified = true;
            return content;
        } catch (DamagedContent e) {
            throw DocumentException.damaged();
        } finally {
            if (!verified && content != null) {
                Arrays.fill(content, (byte) 0);
            }
        }
    }

    /**
     * The same checks as {@link #read} without holding the document: it goes through memory a
     * block at a time and nothing of it is kept.
     */
    static boolean isIntact(Path file, String name, UnaryOperator<byte[]> fileKey,
            String expectedHash) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[64 * 1024];
        try (InputStream plain = open(file, name, fileKey)) {
            for (int read = plain.read(buffer); read >= 0; read = plain.read(buffer)) {
                digest.update(buffer, 0, read);
            }
        } catch (DamagedContent | DocumentException e) {
            return false;
        } finally {
            Arrays.fill(buffer, (byte) 0);
        }
        return HexFormat.of().formatHex(digest.digest()).equals(expectedHash);
    }

    private static final class DamagedContent extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /** The plaintext of a file whose header is that of the given name. */
    private static InputStream open(Path file, String name, UnaryOperator<byte[]> fileKey)
            throws IOException, DocumentException {
        InputStream in = new BufferedInputStream(Files.newInputStream(file));
        boolean opened = false;
        try {
            byte[] header = in.readNBytes(HEADER_LENGTH);
            if (header.length != HEADER_LENGTH) {
                throw DocumentException.damaged();
            }
            ByteBuffer fields = ByteBuffer.wrap(header);
            byte[] magic = new byte[MAGIC.length];
            fields.get(magic);
            short version = fields.getShort();
            int blockSize = fields.getInt();
            byte[] salt = new byte[SALT_LENGTH];
            byte[] identifier = new byte[ID_LENGTH];
            fields.get(salt).get(identifier);
            if (!Arrays.equals(magic, MAGIC) || version != VERSION
                    || blockSize != BlockStreams.BLOCK_SIZE
                    || !name.equals(HexFormat.of().formatHex(identifier) + EXTENSION)) {
                throw DocumentException.damaged();
            }
            byte[] key = fileKey.apply(salt);
            try {
                InputStream plain =
                        BlockStreams.decrypting(in, key, header, DamagedContent::new);
                opened = true;
                return plain;
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } finally {
            if (!opened) {
                in.close();
            }
        }
    }

    /** The size of the file of a document of that many bytes. */
    static long sizeOf(long plain) {
        // Header, the content and, per block, its flag, length and tag.
        long blocks = Math.max(1, (plain + BlockStreams.BLOCK_SIZE - 1) / BlockStreams.BLOCK_SIZE);
        return HEADER_LENGTH + plain + blocks * (1 + 4 + 16);
    }

    private static byte[] header(byte[] salt, byte[] identifier) {
        return ByteBuffer.allocate(HEADER_LENGTH).put(MAGIC).putShort(VERSION)
                .putInt(BlockStreams.BLOCK_SIZE).put(salt).put(identifier).array();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
