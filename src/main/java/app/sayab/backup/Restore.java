package app.sayab.backup;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.ClinicException;
import app.sayab.clinic.DocumentLog;
import app.sayab.clinic.Patients;
import app.sayab.db.Database;
import app.sayab.documents.Documents;
import app.sayab.security.AccessException;
import app.sayab.security.OpenedKeys;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.stream.Stream;

/**
 * Restores a backup into the data folder, on a new computer or over existing data, which are
 * moved aside and never deleted (RQ-37, U-C5-4). No session may be open.
 *
 * <p>Over existing data it takes two moves. A marker file written before them lets
 * {@link #recoverInterrupted()}, which has to run at start-up, finish or undo the restoration.
 */
public final class Restore {

    /** A backup found in a folder. The local date and time are those of its name. */
    public record Available(Path file, LocalDateTime created) {
    }

    private static final Logger LOG = Logger.getLogger(Restore.class.getName());
    static final String MARKER = "restauracion.pendiente";
    private static final String STAGING = "restauracion-";
    private static final String PREVIOUS = "datos-anteriores-";
    // The same form for the names of the backups and of the folders of former data.
    private static final DateTimeFormatter NAME_TIME =
            DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmm").withResolverStyle(ResolverStyle.STRICT);

    private final DataFolders folders;
    private final Clock clock;

    public Restore(DataFolders folders, Clock clock) {
        this.folders = folders;
        this.clock = clock;
    }

    /**
     * The backups of a folder, the newest first, to propose it. Only the names are looked at: a
     * file that OneDrive keeps in the cloud is not downloaded until it is chosen. A file with
     * another name is not listed, although it can still be restored.
     */
    public static List<Available> available(Path folder) throws BackupException {
        ThreadGuard.check();
        List<Named> found = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Matcher name = OwnBackups.NAME.matcher(file.getFileName().toString());
                if (!name.matches() || !Files.isRegularFile(file)) {
                    continue;
                }
                try {
                    LocalDateTime created = LocalDateTime.parse(name.group(1), NAME_TIME);
                    // The first backup of a minute has no suffix; the next ones start at 2.
                    int order = name.group(2) == null ? 1 : Integer.parseInt(name.group(2));
                    found.add(new Named(new Available(file, created), order));
                } catch (DateTimeParseException e) {
                    continue;
                }
            }
        } catch (IOException e) {
            AppLog.failure(LOG, "Folder not readable", e);
            throw new BackupException("No se puede leer la carpeta.");
        }
        return found.stream()
                .sorted(Comparator.comparing((Named named) -> named.backup().created())
                        .thenComparingInt(Named::order)
                        .reversed())
                .map(Named::backup)
                .toList();
    }

    private record Named(Available backup, int order) {
    }

    /** A document that could not be brought back: whose it is and its original name. */
    public record Missing(Patients.Data patient, String document) {

        // Names must not reach a log by accident.
        @Override
        public String toString() {
            return "Missing document";
        }
    }

    /** Verifies the whole backup with the password it had when it was made. */
    public Prepared withPassword(Path backup, char[] password) throws BackupException {
        return withPassword(backup, password, Backups.Progress.NONE);
    }

    public Prepared withPassword(Path backup, char[] password, Backups.Progress progress)
            throws BackupException {
        return prepare(backup, keyFile -> OpenedKeys.withPassword(keyFile, password), progress);
    }

    public Prepared withRecoveryCode(Path backup, char[] code) throws BackupException {
        return withRecoveryCode(backup, code, Backups.Progress.NONE);
    }

    public Prepared withRecoveryCode(Path backup, char[] code, Backups.Progress progress)
            throws BackupException {
        return prepare(backup, keyFile -> OpenedKeys.withRecoveryCode(keyFile, code), progress);
    }

    @FunctionalInterface
    private interface Opener {
        Optional<OpenedKeys> open(byte[] keyFile);
    }

    private Prepared prepare(Path backup, Opener opener, Backups.Progress progress)
            throws BackupException {
        ThreadGuard.check();
        try {
            BackupFormat.Header header;
            try (InputStream in = Files.newInputStream(backup)) {
                header = BackupFormat.Header.read(in);
            }
            OpenedKeys keys = opener.open(header.keyFile()).orElseThrow(
                    () -> new BackupException(
                            "La contraseña o el código no abren este respaldo."));
            boolean ready = false;
            Path staging = null;
            try {
                Files.createDirectories(folders.tmp());
                staging = Files.createTempDirectory(folders.tmp(), STAGING);
                Archive.extract(backup, keys, staging, true);
                List<Missing> missing = documents(backup, header.version(), staging, keys,
                        progress);
                Prepared prepared =
                        new Prepared(header.created(), dataDate(), staging, keys, missing);
                ready = true;
                return prepared;
            } finally {
                if (!ready) {
                    keys.close();
                    if (staging != null) {
                        Archive.deleteRecursively(staging);
                    }
                }
            }
        } catch (BackupException e) {
            throw e;
        } catch (AccessException.KeyFileDamaged e) {
            throw BackupException.damaged();
        } catch (IOException e) {
            AppLog.failure(LOG, "Restore not prepared", e);
            throw new BackupException("No se pudo leer el respaldo.");
        }
    }

    /**
     * Brings the documents that the restored database lists into {@code staging}, each one
     * verified. A version 2 backup already put them there. One of version 3 takes them from
     * the data of this computer, if they are there, or else from the folder beside it.
     *
     * @return those that are nowhere or do not verify
     */
    private List<Missing> documents(Path backup, int version, Path staging, OpenedKeys keys,
            Backups.Progress progress) throws IOException {
        byte[] databaseKey = keys.databaseKey();
        try (Database database = Database.open(staging.resolve(Database.FILE_NAME), databaseKey)) {
            Clinic clinic = new Clinic(database, clock);
            List<DocumentLog.Expected> expected = clinic.documentLog().expected();
            Path into = staging.resolve(DataFolders.DOCUMENTS);
            Path local = folders.data().resolve(DataFolders.DOCUMENTS);
            Path beside = backup.toAbsolutePath().resolveSibling(DocumentCopies.FOLDER);
            List<Missing> missing = new ArrayList<>();
            int done = 0;
            for (DocumentLog.Expected document : expected) {
                boolean there = Documents.isFileName(document.fileName());
                Path target = there ? into.resolve(document.fileName()) : null;
                if (there && version == BackupFormat.VERSION) {
                    progress.report(++done, expected.size());
                    there = bring(local, target, document, keys)
                            || bring(beside, target, document, keys);
                } else if (there) {
                    there = Files.isRegularFile(target);
                }
                if (!there) {
                    DocumentLog.Entry entry = clinic.documentLog().find(document.id());
                    missing.add(new Missing(clinic.patients().find(entry.patientId()).data(),
                            entry.name()));
                }
            }
            return missing;
        } catch (SQLException | ClinicException e) {
            AppLog.failure(LOG, "Documents of the backup not listed", e);
            throw new BackupException("No se pudo leer el respaldo.");
        } finally {
            Arrays.fill(databaseKey, (byte) 0);
        }
    }

    /** Copies one document and verifies the copy, which is removed if it is not right. */
    private boolean bring(Path folder, Path target, DocumentLog.Expected document,
            OpenedKeys keys) throws IOException {
        Path source = folder.resolve(document.fileName());
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        boolean good = false;
        try {
            Publisher.copy(source, target);
            good = Documents.isIntact(target, keys::documentFileKey, document.hash());
        } catch (IOException e) {
            // Without room, nothing else could be brought either.
            if (Files.getFileStore(target.getParent()).getUsableSpace() < Files.size(source)) {
                throw new BackupException("No hay espacio en esta computadora para restaurar.");
            }
            // Such as a file that OneDrive cannot download now.
            AppLog.failure(LOG, "Document not copied", e);
        } finally {
            if (!good) {
                Files.deleteIfExists(target);
            }
        }
        return good;
    }

    /** When the current database was last written, readable even if it is damaged. */
    private Optional<Instant> dataDate() throws IOException {
        Instant latest = null;
        for (String name : List.of(Database.FILE_NAME, Database.FILE_NAME + "-wal")) {
            Path file = folders.data().resolve(name);
            if (Files.isRegularFile(file)) {
                Instant modified = Files.getLastModifiedTime(file).toInstant();
                if (latest == null || modified.isAfter(latest)) {
                    latest = modified;
                }
            }
        }
        return Optional.ofNullable(latest);
    }

    /** A verified restoration waiting for confirmation. Nothing has been changed yet. */
    public final class Prepared implements AutoCloseable {

        private final Instant backupDate;
        private final Optional<Instant> currentDataDate;
        private final Path staging;
        private final OpenedKeys keys;
        private final List<Missing> missing;
        private boolean done;
        // Lets a test stop between the two moves, as a power cut would.
        Runnable betweenMoves = () -> {
        };

        private Prepared(Instant backupDate, Optional<Instant> currentDataDate, Path staging,
                OpenedKeys keys, List<Missing> missing) {
            this.missing = List.copyOf(missing);
            this.backupDate = backupDate;
            this.currentDataDate = currentDataDate;
            this.staging = staging;
            this.keys = keys;
        }

        public Instant backupDate() {
            return backupDate;
        }

        /** The documents that will not be there after restoring. */
        public List<Missing> missing() {
            return missing;
        }

        /** Empty if there are no data to replace; anything newer than the backup is lost. */
        public Optional<Instant> currentDataDate() {
            return currentDataDate;
        }

        /** Returns the folder where the former data were moved, if there were any. */
        public Optional<Path> commit() throws BackupException {
            ThreadGuard.check();
            if (done) {
                throw new IllegalStateException("Already used");
            }
            try {
                record();
                Optional<Path> previous = replace();
                done = true;
                keys.close();
                LOG.info("Backup restored");
                return previous;
            } catch (IOException | SQLException e) {
                AppLog.failure(LOG, "Restore failed", e);
                throw new BackupException("No se pudo restaurar el respaldo.");
            }
        }

        /** Writes {@code restaurar_respaldo} in the restored database. */
        private void record() throws IOException, SQLException {
            byte[] key = keys.databaseKey();
            try (Database database =
                    Database.open(staging.resolve(Database.FILE_NAME), key)) {
                new Clinic(database, clock).backups().restored();
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        }

        private Optional<Path> replace() throws IOException {
            Path data = folders.data();
            if (isEmptyOrAbsent(data)) {
                Files.deleteIfExists(data);
                move(staging, data);
                return Optional.empty();
            }
            Path previous = freePrevious();
            Path marker = folders.tmp().resolve(MARKER);
            writeDurably(marker, previous.getFileName() + "\n" + staging.getFileName());
            try {
                move(data, previous);
                betweenMoves.run();
                move(staging, data);
            } catch (IOException e) {
                recoverMarked(false);
                throw e;
            }
            Files.delete(marker);
            return Optional.of(previous);
        }

        private Path freePrevious() {
            String base = PREVIOUS + NAME_TIME.format(clock.instant().atZone(clock.getZone()));
            Path previous = folders.root().resolve(base);
            for (int i = 2; Files.exists(previous); i++) {
                previous = folders.root().resolve(base + "-" + i);
            }
            return previous;
        }

        /** Discards the prepared files if they were not used. */
        @Override
        public void close() throws BackupException {
            if (done) {
                return;
            }
            done = true;
            keys.close();
            try {
                Archive.deleteRecursively(staging);
            } catch (IOException e) {
                AppLog.failure(LOG, "Prepared files not removed", e);
                throw new BackupException("No se pudieron borrar los archivos temporales.");
            }
        }
    }

    /**
     * To be called at start-up, before anything else uses the folders. Finishes a restoration
     * that was interrupted between its two moves if what was prepared is still there, undoes it
     * otherwise, and empties the temporary folder.
     */
    public void recoverInterrupted() throws BackupException {
        ThreadGuard.check();
        try {
            recoverMarked(true);
            if (Files.isDirectory(folders.tmp())) {
                try (Stream<Path> leftovers = Files.list(folders.tmp())) {
                    for (Path leftover : leftovers.toList()) {
                        Archive.deleteRecursively(leftover);
                    }
                }
            }
        } catch (IOException e) {
            AppLog.failure(LOG, "Interrupted restore not recovered", e);
            throw new BackupException("No se pudo completar una restauración interrumpida.");
        }
    }

    private void recoverMarked(boolean finish) throws IOException {
        Path marker = folders.tmp().resolve(MARKER);
        if (!Files.isRegularFile(marker)) {
            return;
        }
        List<String> lines = Files.readAllLines(marker, StandardCharsets.UTF_8);
        // Without both names the marker was not fully written, so nothing had been moved.
        if (lines.size() == 2 && lines.get(0).startsWith(PREVIOUS)
                && lines.get(1).startsWith(STAGING)) {
            Path previous = folders.root().resolve(lines.get(0));
            Path staging = folders.tmp().resolve(lines.get(1));
            if (!Files.exists(folders.data()) && Files.isDirectory(previous)) {
                if (finish && Files.isRegularFile(staging.resolve(Database.FILE_NAME))) {
                    move(staging, folders.data());
                    LOG.warning("Interrupted restore finished");
                } else {
                    move(previous, folders.data());
                    LOG.warning("Interrupted restore undone");
                }
            }
        }
        Files.delete(marker);
    }

    /** The content is on the disk when this returns. */
    private static void writeDurably(Path file, String content) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
            ByteBuffer buffer = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            channel.force(true);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
    }

    private static boolean isEmptyOrAbsent(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return true;
        }
        try (Stream<Path> content = Files.list(directory)) {
            return content.findAny().isEmpty();
        }
    }
}
