package app.sayab.backup;

import app.sayab.db.Database;
import app.sayab.security.AccessException;
import app.sayab.security.DataKeys;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.logging.Logger;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Creates, verifies and restores encrypted backups. A backup is a ZIP holding the encrypted
 * database, the key file, the documents folder and a manifest with their SHA-256, wrapped by
 * {@link BackupCrypto}. The plaintext ZIP is never written to disk. The password is that of the
 * account: it encrypts the backup and opens the key file, which gives the database key.
 *
 * <p>Limit of the proof of concept: verification and restoration keep the backup in memory.
 */
public final class BackupService {

    /** Folder of the attached files, inside the data directory. */
    public static final String DOCUMENTS_DIRECTORY = "documents";

    static final String KEYS = "sayab.keys";
    static final String MANIFEST = "manifest.txt";
    private static final String MANIFEST_HEADER = "sayab-backup 1";
    private static final Logger LOG = Logger.getLogger(BackupService.class.getName());

    private BackupService() {
    }

    /**
     * Backs up the data directory into {@code target}, which must not exist. The application's
     * connection to the database must be closed. The file only takes its final name after it
     * has been verified.
     */
    public static void create(Path dataDirectory, Path target, char[] password)
            throws IOException, SQLException {
        if (Files.exists(target)) {
            throw new FileAlreadyExistsException(target.toString());
        }
        Path parent = target.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        // Before writing anything: a wrong password stops here. It also repairs the key file.
        byte[] key = databaseKey(dataDirectory, password);
        Path work = Files.createTempDirectory(parent, ".sayab-backup-");
        try {
            Path databaseCopy = copyDatabase(dataDirectory, work, key);

            Map<String, Path> files = new LinkedHashMap<>();
            files.put(Database.FILE_NAME, databaseCopy);
            files.put(KEYS, dataDirectory.resolve(KEYS));
            files.putAll(documents(dataDirectory));

            Path partial = work.resolve("backup.part");
            write(files, partial, password);
            verify(partial, password);
            publish(partial, target);
        } finally {
            Arrays.fill(key, (byte) 0);
            deleteRecursively(work);
        }
        LOG.info("Backup created");
    }

    /**
     * Gives the verified file its final name without ever overwriting: an atomic move would
     * replace a file created since the first check. A hard link fails instead, atomically. The
     * partial file is removed with the work directory.
     */
    static void publish(Path partial, Path target) throws IOException {
        try {
            Files.createLink(target, partial);
        } catch (FileAlreadyExistsException e) {
            throw e;
        } catch (FileSystemException | UnsupportedOperationException e) {
            // File systems such as exFAT have no hard links.
            copyToNewFile(partial, target);
        }
    }

    /** Copies into a file that must not exist. Not atomic, but it never overwrites. */
    static void copyToNewFile(Path source, Path target) throws IOException {
        OutputStream out = Files.newOutputStream(
                target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        boolean complete = false;
        try {
            try (out) {
                Files.copy(source, out);
            }
            complete = true;
        } finally {
            if (!complete) {
                // Only reached for a file that this call created.
                Files.deleteIfExists(target);
            }
        }
    }

    /**
     * Checks that the backup decrypts, that its files match the manifest and that its database
     * opens with the key that the password gets from its key file.
     */
    public static void verify(Path backup, char[] password) throws IOException, SQLException {
        Map<String, byte[]> entries = read(backup, password);
        Path parent = backup.toAbsolutePath().getParent();
        Path work = Files.createTempDirectory(parent, ".sayab-verify-");
        try {
            Path database = work.resolve(Database.FILE_NAME);
            Files.write(database, entries.get(Database.FILE_NAME));
            Files.write(work.resolve(KEYS), entries.get(KEYS));
            checkDatabase(database, work, password);
        } finally {
            deleteRecursively(work);
        }
        LOG.info("Backup verified");
    }

    /** Restores into a directory that does not exist or is empty. Otherwise nothing is touched. */
    public static void restore(Path backup, Path targetDirectory, char[] password)
            throws IOException, SQLException {
        Path target = targetDirectory.toAbsolutePath().normalize();
        requireEmptyOrAbsent(target);
        Map<String, byte[]> entries = read(backup, password);

        Files.createDirectories(target.getParent());
        Path staging = Files.createTempDirectory(target.getParent(), ".sayab-restore-");
        try {
            Files.createDirectory(staging.resolve(DOCUMENTS_DIRECTORY));
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                Path file = staging.resolve(entry.getKey()).normalize();
                if (!file.startsWith(staging)) {
                    throw new BackupException("Invalid path in backup");
                }
                Files.createDirectories(file.getParent());
                Files.write(file, entry.getValue());
            }
            checkDatabase(staging.resolve(Database.FILE_NAME), staging, password);
            // Fails, leaving the target untouched, if something was written there meanwhile.
            Files.deleteIfExists(target);
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            deleteRecursively(staging);
        }
        LOG.info("Backup restored");
    }

    /**
     * Copies the encrypted database file after folding the write-ahead log into it. SQLite must
     * have no open connection while the file is copied: on POSIX systems closing any other
     * descriptor of the file would drop its locks.
     */
    private static Path copyDatabase(Path dataDirectory, Path work, byte[] key)
            throws IOException, SQLException {
        Path source = dataDirectory.resolve(Database.FILE_NAME);
        try (Database database = Database.open(source, key);
                Statement statement = database.connection().createStatement();
                ResultSet result = statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)")) {
            if (!result.next() || result.getInt(1) != 0) {
                throw new BackupException("The database is busy");
            }
        }
        // SQLite removes the log when the last connection closes.
        Path wal = dataDirectory.resolve(Database.FILE_NAME + "-wal");
        if (Files.exists(wal)) {
            throw new BackupException("The database is still open elsewhere");
        }
        Path copy = work.resolve(Database.FILE_NAME);
        Files.copy(source, copy);
        checkDatabase(copy, key);
        return copy;
    }

    private static void checkDatabase(Path file, Path keysDirectory, char[] password)
            throws IOException, SQLException {
        byte[] key = databaseKey(keysDirectory, password);
        try {
            checkDatabase(file, key);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static byte[] databaseKey(Path directory, char[] password) throws IOException {
        try {
            return DataKeys.databaseKey(directory, password).orElseThrow(
                    () -> new BackupException("The password does not open the key file"));
        } catch (AccessException.KeyFileDamaged e) {
            throw new BackupException("The key file is missing or damaged");
        }
    }

    private static void checkDatabase(Path file, byte[] key) throws IOException, SQLException {
        try (Database database = Database.open(file, key);
                Statement statement = database.connection().createStatement();
                ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
            if (!result.next() || !"ok".equals(result.getString(1))) {
                throw new BackupException("The database failed the integrity check");
            }
        }
    }

    private static Map<String, Path> documents(Path dataDirectory) throws IOException {
        Map<String, Path> documents = new TreeMap<>();
        Path root = dataDirectory.resolve(DOCUMENTS_DIRECTORY);
        if (!Files.isDirectory(root)) {
            return documents;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : (Iterable<Path>) paths::iterator) {
                if (Files.isSymbolicLink(path)) {
                    throw new BackupException("Links are not allowed in the documents folder");
                }
                if (Files.isRegularFile(path)) {
                    String name = dataDirectory.relativize(path).toString().replace('\\', '/');
                    if (name.indexOf('\n') >= 0 || name.indexOf('\r') >= 0) {
                        throw new BackupException("Invalid document file name");
                    }
                    documents.put(name, path);
                }
            }
        }
        return documents;
    }

    private static void write(Map<String, Path> files, Path target, char[] password)
            throws IOException {
        StringBuilder manifest = new StringBuilder(MANIFEST_HEADER).append('\n')
                .append("created ").append(Instant.now()).append('\n');
        try (OutputStream out = Files.newOutputStream(target);
                ZipOutputStream zip =
                        new ZipOutputStream(BackupCrypto.encrypting(out, password))) {
            // Stored, not compressed: the database is already encrypted and PDFs and images do
            // not shrink. It also lets the tests prove that encryption alone hides the content.
            zip.setLevel(Deflater.NO_COMPRESSION);
            for (Map.Entry<String, Path> file : files.entrySet()) {
                byte[] content = Files.readAllBytes(file.getValue());
                manifest.append("file ").append(sha256(content)).append(' ')
                        .append(content.length).append(' ').append(file.getKey()).append('\n');
                add(zip, file.getKey(), content);
            }
            add(zip, MANIFEST, manifest.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void add(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }

    /** Decrypts the backup and returns its files, already checked against the manifest. */
    private static Map<String, byte[]> read(Path backup, char[] password) throws IOException {
        byte[] plaintext = BackupCrypto.decrypt(Files.readAllBytes(backup), password);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (InputStream in = new ByteArrayInputStream(plaintext);
                ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        } catch (ZipException e) {
            throw new BackupException("Invalid backup content", e);
        }
        byte[] manifest = entries.remove(MANIFEST);
        if (manifest == null) {
            throw new BackupException("The backup has no manifest");
        }
        checkManifest(new String(manifest, StandardCharsets.UTF_8), entries);
        return entries;
    }

    private static void checkManifest(String manifest, Map<String, byte[]> entries)
            throws BackupException {
        List<String> lines = manifest.lines().toList();
        if (lines.isEmpty() || !MANIFEST_HEADER.equals(lines.get(0))) {
            throw new BackupException("Unsupported manifest");
        }
        int listed = 0;
        for (String line : lines) {
            if (!line.startsWith("file ")) {
                continue;
            }
            String[] parts = line.split(" ", 4);
            byte[] content = parts.length == 4 ? entries.get(parts[3]) : null;
            if (content == null || !parts[1].equals(sha256(content))
                    || !parts[2].equals(Integer.toString(content.length))) {
                throw new BackupException("A file does not match the manifest");
            }
            listed++;
        }
        if (listed != entries.size() || !entries.containsKey(Database.FILE_NAME)
                || !entries.containsKey(KEYS)) {
            throw new BackupException("The backup content does not match the manifest");
        }
    }

    private static void requireEmptyOrAbsent(Path target) throws IOException {
        if (!Files.exists(target)) {
            return;
        }
        if (!Files.isDirectory(target)) {
            throw new BackupException("The restore target is not a directory");
        }
        try (Stream<Path> content = Files.list(target)) {
            if (content.findAny().isPresent()) {
                throw new BackupException("The restore target is not empty");
            }
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                    throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException error)
                    throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
