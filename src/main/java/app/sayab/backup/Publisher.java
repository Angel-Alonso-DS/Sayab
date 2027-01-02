package app.sayab.backup;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Puts a file in a destination folder without ever overwriting. It is copied as
 * {@code <name>.part} and only gets its name once complete, so no partial file has the final one.
 */
final class Publisher {

    /** Creates a hard link; replaced in tests to act as a disk without them. */
    @FunctionalInterface
    interface Linker {
        void link(Path link, Path existing) throws IOException;
    }

    /** Copies into a new file and leaves it on the disk; replaced in tests to fail. */
    @FunctionalInterface
    interface Copier {
        void copy(Path source, Path part) throws IOException;
    }

    /** Looks at the complete copy before it gets its name; throws if it must not. */
    @FunctionalInterface
    interface Check {
        void accept(Path part) throws IOException;
    }

    static final String PART = ".part";

    private Publisher() {
    }

    static Path publish(Path source, Path folder, String name) throws IOException {
        return publish(source, folder, name, (link, existing) ->
                Files.createLink(link, existing));
    }

    static Path publish(Path source, Path folder, String name, Linker linker)
            throws IOException {
        return publish(source, folder, name, linker, Publisher::copy, part -> { });
    }

    static Path publish(Path source, Path folder, String name, Copier copier, Check check)
            throws IOException {
        return publish(source, folder, name, (link, existing) ->
                Files.createLink(link, existing), copier, check);
    }

    private static Path publish(Path source, Path folder, String name, Linker linker,
            Copier copier, Check check) throws IOException {
        Path target = folder.resolve(name);
        Path part = folder.resolve(name + PART);
        // A leftover of a former attempt under the same name.
        Files.deleteIfExists(part);
        try {
            copier.copy(source, part);
            check.accept(part);
            try {
                linker.link(target, part);
            } catch (FileAlreadyExistsException e) {
                throw e;
            } catch (FileSystemException | UnsupportedOperationException e) {
                // Disks such as exFAT have no hard links. A move without replacing also
                // refuses to overwrite.
                Files.move(part, target);
            }
        } finally {
            Files.deleteIfExists(part);
        }
        return target;
    }

    static void copy(Path source, Path part) throws IOException {
        try (FileChannel in = FileChannel.open(source, StandardOpenOption.READ);
                FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
            while (in.read(buffer) >= 0) {
                buffer.flip();
                while (buffer.hasRemaining()) {
                    out.write(buffer);
                }
                buffer.clear();
            }
            // On the disk before it gets its final name.
            out.force(true);
        }
    }
}
