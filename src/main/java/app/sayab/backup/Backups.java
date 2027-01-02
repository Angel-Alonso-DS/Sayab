package app.sayab.backup;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.clinic.BackupLog;
import app.sayab.clinic.ClinicException;
import app.sayab.clinic.DocumentLog;
import app.sayab.db.Database;
import app.sayab.documents.IntegrityCheck;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

/**
 * The backups of an open session (RQ-35, RQ-36). No password is asked: the data key of the
 * session is enough. The caller saves any open draft before asking for one.
 */
public final class Backups {

    /** Days without a verified backup in the chosen folder after which it is overdue. */
    static final int OVERDUE_DAYS = 3;
    static final int LOCAL_COPIES = 2;
    public static final String NO_SPACE = "La carpeta de respaldo no tiene espacio.";

    private static final Logger LOG = Logger.getLogger(Backups.class.getName());
    private static final DateTimeFormatter NAME_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmm");

    /**
     * What a backup left. A file is empty if it did not reach that destination;
     * {@code folderFailed} tells that apart from no folder being chosen, and {@code noSpace}
     * says why. {@code missingOrDamaged} counts the documents of this computer and
     * {@code conflicts} those of the chosen folder that made it incomplete.
     */
    public record Result(Optional<Path> folderFile, Optional<Path> localFile,
            boolean folderFailed, long size, int missingOrDamaged, int conflicts,
            boolean noSpace) {
    }

    /** Told before each document is copied. */
    @FunctionalInterface
    public interface Progress {
        Progress NONE = (done, total) -> { };

        void report(int done, int total);
    }

    /** The free bytes of the disk of a folder; replaced in tests to have none. */
    @FunctionalInterface
    interface Space {
        long usable(Path folder) throws IOException;
    }

    /** What is done with a file just published; replaced in tests to damage it. */
    @FunctionalInterface
    interface Published {
        void accept(Path file) throws IOException;
    }

    Published beforeVerifying = file -> {
    };
    Publisher.Copier copier = Publisher::copy;
    Space space = folder -> Files.getFileStore(folder).getUsableSpace();

    private final Session session;
    private final DataFolders folders;
    private final Clock clock;

    public Backups(Session session, DataFolders folders, Clock clock) {
        this.session = session;
        this.folders = folders;
        this.clock = clock;
    }

    /** The folder chosen by the doctor, if any. */
    public Optional<Path> folder() {
        return log().folder().map(Path::of);
    }

    /** Creates the folder if needed. It cannot be inside the data of Sayab, nor contain it. */
    public void chooseFolder(Path folder) throws BackupException {
        ThreadGuard.check();
        try {
            Files.createDirectories(folder);
            Files.createDirectories(folders.root());
            Path chosen = folder.toRealPath();
            Path root = folders.root().toRealPath();
            if (chosen.startsWith(root) || root.startsWith(chosen)) {
                throw new BackupException(
                        "La carpeta de respaldo no puede ser la de los datos de Sayab.");
            }
            log().setFolder(chosen.toString());
        } catch (BackupException e) {
            throw e;
        } catch (IOException e) {
            AppLog.failure(LOG, "Backup folder not usable", e);
            throw new BackupException("No se puede usar esa carpeta.");
        }
    }

    /**
     * Makes a backup, verifies it and leaves it in the chosen folder and in the local one. The
     * database is closed for a moment to copy it. The documents that the chosen folder lacks
     * are copied there first. Fails if the backup reaches neither destination.
     */
    public Result create(BackupLog.Kind kind) throws BackupException {
        return create(kind, Progress.NONE);
    }

    public Result create(BackupLog.Kind kind, Progress progress) throws BackupException {
        ThreadGuard.check();
        try (OpenedKeys keys = session.keys()) {
            Files.createDirectories(folders.tmp());
            Path work = Files.createTempDirectory(folders.tmp(), "respaldo-");
            try {
                return create(kind, progress, keys, work);
            } finally {
                Archive.deleteRecursively(work);
            }
        } catch (BackupException e) {
            throw e;
        } catch (IOException | ClinicException e) {
            AppLog.failure(LOG, "Backup failed", e);
            throw new BackupException("No se pudo crear el respaldo.");
        }
    }

    private Result create(BackupLog.Kind kind, Progress progress, OpenedKeys keys, Path work)
            throws IOException {
        Path copy = work.resolve(Database.FILE_NAME);
        byte[] databaseKey = keys.databaseKey();
        try {
            log().whileClosed(databaseKey, file -> Files.copy(file, copy));
        } finally {
            Arrays.fill(databaseKey, (byte) 0);
        }

        Instant now = clock.instant();
        Path built = work.resolve("respaldo.sayabbak");
        // The same thread writes to the database, so these are the documents of the copy.
        List<DocumentLog.Expected> documents = session.clinic().documentLog().expected();
        Archive.write(built, BackupFormat.Header.of(now, Database.SCHEMA_VERSION,
                keys.keyFile()), keys, copy, documents);
        verify(built, keys, work);
        Archive.Digest digest;
        try (InputStream in = Files.newInputStream(built)) {
            digest = Archive.copy(in, OutputStream.nullOutputStream());
        }

        Optional<Path> chosen = folder();
        Files.createDirectories(folders.localBackups());
        String name = freeName(now, chosen);
        Set<String> unusable = IntegrityCheck.recheck(folders, documents, keys);

        // The documents go first, so that every published backup has them beside.
        Failure failure = new Failure();
        int conflicts = 0;
        Optional<Path> folderFile = Optional.empty();
        if (chosen.isPresent()) {
            Path folder = chosen.get();
            boolean copied = true;
            if (!documents.isEmpty()) {
                try {
                    DocumentCopies.Outcome outcome = DocumentCopies.copy(folder,
                            folders.data().resolve(DataFolders.DOCUMENTS), documents, unusable,
                            keys, source(failure), progress);
                    conflicts = outcome.conflicts();
                    IntegrityCheck.record(folders, outcome.damaged());
                    unusable.addAll(outcome.damaged());
                } catch (IOException e) {
                    AppLog.failure(LOG, "Documents not copied", e);
                    copied = false;
                    failure.diagnose(folder);
                    log().failed(kind, BackupLog.Destination.FOLDER,
                            folder.resolve(name).toString());
                }
            }
            if (copied) {
                folderFile = deliver(kind, BackupLog.Destination.FOLDER, built, folder, name,
                        digest, unusable.isEmpty() && conflicts == 0, keys, work,
                        source(failure));
                if (folderFile.isEmpty()) {
                    failure.diagnose(folder);
                }
            }
        }
        int missing = unusable.size();
        Optional<Path> localFile = deliver(kind, BackupLog.Destination.LOCAL, built,
                folders.localBackups(), name, digest, missing == 0, keys, work, Publisher::copy);
        if (folderFile.isEmpty() && localFile.isEmpty()) {
            throw new BackupException(failure.noSpace ? NO_SPACE : "No se pudo crear el respaldo.");
        }
        log().created();
        // A backup with documents inside may hold the only good copy of one: while any is
        // missing or in doubt, none of those is removed. The others hold none.
        boolean whole = missing == 0 && conflicts == 0;
        if (!whole) {
            LOG.warning("Documents missing or damaged: " + missing + ", in conflict: "
                    + conflicts);
        }
        folderFile.ifPresent(file -> retain(file, whole));
        localFile.ifPresent(file -> rotateLocal(file, keys, whole));
        LOG.info("Backup created");
        return new Result(folderFile, localFile, chosen.isPresent() && folderFile.isEmpty(),
                digest.size(), missing, conflicts, failure.noSpace);
    }

    /** What is known about a failure to write in the chosen folder. */
    private final class Failure {

        private long wanted;
        private boolean noSpace;

        // By the free bytes: the message of the system depends on its language.
        void diagnose(Path folder) {
            try {
                noSpace = Files.isDirectory(folder) && space.usable(folder) < wanted;
            } catch (IOException e) {
                AppLog.failure(LOG, "Free space not known", e);
            }
        }
    }

    // The copier, noting how much room the file being copied needs.
    private Publisher.Copier source(Failure failure) {
        return (from, part) -> {
            failure.wanted = Files.size(from);
            copier.copy(from, part);
        };
    }

    /** Publishes and verifies what was published. A failure is recorded and leaves no file. */
    private Optional<Path> deliver(BackupLog.Kind kind, BackupLog.Destination destination,
            Path built, Path folder, String name, Archive.Digest digest, boolean complete,
            OpenedKeys keys, Path work, Publisher.Copier copy) {
        String path = folder.resolve(name).toString();
        try {
            Path published = Publisher.publish(built, folder, name, copy, part -> { });
            try {
                beforeVerifying.accept(published);
                verify(published, keys, work);
            } catch (IOException e) {
                // Just created by this call.
                Files.deleteIfExists(published);
                throw e;
            }
            log().succeeded(kind, destination, path, digest.size(), digest.hash(), complete);
            return Optional.of(published);
        } catch (IOException e) {
            AppLog.failure(LOG, "Backup not delivered", e);
            log().failed(kind, destination, path);
            return Optional.empty();
        }
    }

    private static void verify(Path backup, OpenedKeys keys, Path work) throws IOException {
        Path into = Files.createTempDirectory(work, "verificacion-");
        try {
            Archive.extract(backup, keys, into, false);
        } finally {
            Archive.deleteRecursively(into);
        }
    }

    // The same name in both destinations, with a suffix if the minute is already taken.
    private String freeName(Instant now, Optional<Path> chosen) {
        String base = "Sayab-" + NAME_TIME.format(now.atZone(clock.getZone()));
        String name = base + ".sayabbak";
        for (int i = 2; taken(name, chosen); i++) {
            name = base + "-" + i + ".sayabbak";
        }
        return name;
    }

    private boolean taken(String name, Optional<Path> chosen) {
        return Files.exists(folders.localBackups().resolve(name))
                || chosen.map(folder -> Files.exists(folder.resolve(name))).orElse(false);
    }

    private void retain(Path created, boolean whole) {
        try {
            Path folder = created.getParent();
            List<Retention.Dated> own = OwnBackups.recorded(folder, log().inFolder());
            Set<Path> kept = Retention.keep(own, today(), clock.getZone());
            remove(own.stream()
                    .filter(dated -> whole || !dated.withDocuments())
                    .map(Retention.Dated::file)
                    .filter(file -> !kept.contains(file) && !file.equals(created)).toList());
        } catch (IOException | ClinicException e) {
            AppLog.failure(LOG, "Old backups not removed", e);
        }
    }

    private void rotateLocal(Path created, OpenedKeys keys, boolean whole) {
        try {
            remove(OwnBackups.byHeader(folders.localBackups(), keys).stream()
                    .filter(dated -> !dated.file().equals(created))
                    .sorted(Comparator.comparing(Retention.Dated::created).reversed())
                    .skip(LOCAL_COPIES - 1)
                    .filter(dated -> whole || !dated.withDocuments())
                    .map(Retention.Dated::file).toList());
        } catch (IOException e) {
            AppLog.failure(LOG, "Old local backups not removed", e);
        }
    }

    // A file that cannot be removed now is tried again after the next backup.
    private void remove(List<Path> files) {
        for (Path file : files) {
            try {
                log().delete(file.toString(), () -> {
                    try {
                        Files.delete(file);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
            } catch (UncheckedIOException | ClinicException e) {
                AppLog.failure(LOG, "Old backup not removed", e);
            }
        }
    }

    /**
     * The documents whose file is missing, has another size or was found damaged by the weekly
     * check. No file is opened.
     */
    public int missingOrDamagedDocuments() {
        return IntegrityCheck.unusable(folders, session.clinic().documentLog().expected()).size();
    }

    /** Whether the latest backup in the chosen folder was left incomplete. */
    public boolean lastIncomplete() {
        return log().lastIncomplete();
    }

    /** Closing the application always calls for a backup (§5). */
    public boolean dueOnClose() {
        return true;
    }

    /** At the first lock of a day without a verified backup. */
    public boolean dueOnLock() {
        return log().lastVerified(null).map(this::date)
                .map(last -> last.isBefore(today())).orElse(true);
    }

    /** More than 3 days without a verified backup in the chosen folder (U-C5-5). */
    public boolean overdue() {
        return log().lastVerified(BackupLog.Destination.FOLDER)
                .or(() -> log().firstAccess())
                .map(since -> ChronoUnit.DAYS.between(date(since), today()) > OVERDUE_DAYS)
                .orElse(false);
    }

    private LocalDate date(Instant instant) {
        return LocalDate.ofInstant(instant, clock.getZone());
    }

    private LocalDate today() {
        return date(clock.instant());
    }

    private BackupLog log() {
        return session.clinic().backups();
    }
}
