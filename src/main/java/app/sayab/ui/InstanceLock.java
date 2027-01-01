package app.sayab.ui;

import app.sayab.ThreadGuard;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;

/** Only one Sayab per data folder: a second one would get in the way of backups and restores. */
public final class InstanceLock implements AutoCloseable {

    static final String NAME = "sayab.lock";

    private final FileChannel channel;

    private InstanceLock(FileChannel channel) {
        this.channel = channel;
    }

    /** Empty if another instance holds it. */
    public static Optional<InstanceLock> acquire(Path root) throws IOException {
        ThreadGuard.check();
        Files.createDirectories(root);
        FileChannel channel = FileChannel.open(root.resolve(NAME), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE);
        FileLock lock;
        try {
            lock = channel.tryLock();
        } catch (OverlappingFileLockException e) {
            lock = null;
        }
        if (lock == null) {
            channel.close();
            return Optional.empty();
        }
        return Optional.of(new InstanceLock(channel));
    }

    /** Closing the channel releases the lock. */
    @Override
    public void close() throws IOException {
        channel.close();
    }
}
