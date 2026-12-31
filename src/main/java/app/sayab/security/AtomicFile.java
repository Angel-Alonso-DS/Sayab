package app.sayab.security;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Small files that are replaced whole and end with the SHA-256 of what comes before. */
final class AtomicFile {

    static final int CHECKSUM_LENGTH = 32;

    private AtomicFile() {
    }

    /** Writes beside the file and then replaces it, so that it is never half written. */
    static void write(Path file, byte[] content) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
        Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    static byte[] withChecksum(byte[] body) {
        byte[] content = Arrays.copyOf(body, body.length + CHECKSUM_LENGTH);
        System.arraycopy(sha256(body), 0, content, body.length, CHECKSUM_LENGTH);
        return content;
    }

    /** The body of an intact file, or null. */
    static byte[] body(byte[] content) {
        if (content.length < CHECKSUM_LENGTH) {
            return null;
        }
        byte[] body = Arrays.copyOf(content, content.length - CHECKSUM_LENGTH);
        byte[] checksum = Arrays.copyOfRange(content, body.length, content.length);
        return MessageDigest.isEqual(checksum, sha256(body)) ? body : null;
    }

    private static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
