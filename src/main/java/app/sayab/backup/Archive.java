package app.sayab.backup;

import app.sayab.db.Database;
import app.sayab.security.OpenedKeys;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The content of a backup: a ZIP with the encrypted database, the key file, the documents and a
 * manifest with their SHA-256. Everything is read and written as a stream; the plaintext ZIP is
 * never written to disk.
 */
final class Archive {

    static final String KEYS = "sayab.keys";
    private static final String KEYS_COPY = "sayab.keys.2";
    static final String MANIFEST = "manifest.txt";
    private static final String MANIFEST_HEADER = "sayab-backup 2";
    private static final int MAX_MANIFEST = 16 * 1024 * 1024;

    private Archive() {
    }

    /** Writes a new file that must not exist. */
    static void write(Path target, BackupFormat.Header header, OpenedKeys keys,
            Path databaseCopy, Path dataDirectory) throws IOException {
        StringBuilder manifest = new StringBuilder(MANIFEST_HEADER).append('\n');
        byte[] key = keys.backupFileKey(header.salt());
        try (OutputStream file = new BufferedOutputStream(
                        Files.newOutputStream(target, StandardOpenOption.CREATE_NEW));
                ZipOutputStream zip = new ZipOutputStream(
                        BackupFormat.encrypting(file, header, key))) {
            // Not compressed: the database is encrypted and PDFs and images do not shrink.
            zip.setLevel(Deflater.NO_COMPRESSION);
            try (InputStream in = Files.newInputStream(databaseCopy)) {
                add(zip, manifest, Database.FILE_NAME, in);
            }
            try (InputStream in = new java.io.ByteArrayInputStream(header.keyFile())) {
                add(zip, manifest, KEYS, in);
            }
            for (Map.Entry<String, Path> document : documents(dataDirectory).entrySet()) {
                try (InputStream in = Files.newInputStream(document.getValue())) {
                    add(zip, manifest, document.getKey(), in);
                }
            }
            zip.putNextEntry(new ZipEntry(MANIFEST));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static void add(ZipOutputStream zip, StringBuilder manifest, String name,
            InputStream content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        Digest digest = copy(content, zip);
        zip.closeEntry();
        manifest.append("file ").append(digest.hash()).append(' ').append(digest.size())
                .append(' ').append(name).append('\n');
    }

    /**
     * Reads a whole backup, authenticating every block, and checks it against its manifest and
     * that its database opens. The files are written into {@code into}: all of them to restore,
     * or only the database to verify.
     *
     * @return how many documents of that database have no file in the backup
     */
    static int extract(Path backup, OpenedKeys keys, Path into, boolean everything)
            throws IOException {
        Map<String, String> found = new HashMap<>();
        String manifest = null;
        try (InputStream file = new BufferedInputStream(Files.newInputStream(backup))) {
            BackupFormat.Header header = BackupFormat.Header.read(file);
            if (header.schemaVersion() > Database.SCHEMA_VERSION) {
                throw new BackupException("El respaldo es de una versión más nueva de Sayab.");
            }
            byte[] key = keys.backupFileKey(header.salt());
            try (InputStream plain = BackupFormat.decrypting(file, header, key);
                    ZipInputStream zip = new ZipInputStream(plain)) {
                for (ZipEntry entry = zip.getNextEntry(); entry != null;
                        entry = zip.getNextEntry()) {
                    String name = entry.getName();
                    if (name.equals(MANIFEST) && manifest == null) {
                        manifest = text(zip);
                        continue;
                    }
                    Path target = target(into, name);
                    boolean write = everything || name.equals(Database.FILE_NAME);
                    if (write) {
                        Files.createDirectories(target.getParent());
                    }
                    Digest digest;
                    try (OutputStream out = write
                            ? Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)
                            : OutputStream.nullOutputStream()) {
                        digest = copy(zip, out);
                    }
                    if (found.put(name, digest.hash() + ' ' + digest.size()) != null) {
                        throw BackupException.damaged();
                    }
                    if (name.equals(KEYS) && !digest.hash().equals(hash(header.keyFile()))) {
                        throw BackupException.damaged();
                    }
                }
                // The ZIP reader stops before the end: the last block must still be checked.
                plain.transferTo(OutputStream.nullOutputStream());
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } catch (ZipException e) {
            throw BackupException.damaged();
        }
        check(manifest, found);
        int missing = checkDatabase(into.resolve(Database.FILE_NAME), keys, found.keySet());
        if (everything) {
            Files.createDirectories(into.resolve(DataFolders.DOCUMENTS));
            Files.copy(into.resolve(KEYS), into.resolve(KEYS_COPY));
        }
        return missing;
    }

    /** Only the three kinds of files, and never outside the folder. */
    private static Path target(Path into, String name) throws BackupException {
        Path target = into.resolve(name).normalize();
        boolean document = name.startsWith(DataFolders.DOCUMENTS + "/")
                && target.startsWith(into.resolve(DataFolders.DOCUMENTS));
        if (!document && !name.equals(Database.FILE_NAME) && !name.equals(KEYS)) {
            throw BackupException.damaged();
        }
        return target;
    }

    private static void check(String manifest, Map<String, String> found)
            throws BackupException {
        if (manifest == null || !manifest.startsWith(MANIFEST_HEADER + "\n")
                || !found.containsKey(Database.FILE_NAME) || !found.containsKey(KEYS)) {
            throw BackupException.damaged();
        }
        Map<String, String> listed = new HashMap<>();
        for (String line : manifest.substring(MANIFEST_HEADER.length() + 1).split("\n")) {
            String[] parts = line.split(" ", 4);
            if (parts.length != 4 || !parts[0].equals("file")) {
                throw BackupException.damaged();
            }
            listed.put(parts[3], parts[1] + ' ' + parts[2]);
        }
        if (!listed.equals(found)) {
            throw BackupException.damaged();
        }
    }

    /**
     * The database opens and is whole. Returns how many of the documents it lists are not among
     * the files.
     */
    private static int checkDatabase(Path file, OpenedKeys keys, Set<String> found)
            throws IOException {
        byte[] key = keys.databaseKey();
        try (Database database = Database.open(file, key);
                Statement statement = database.connection().createStatement()) {
            try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equals(result.getString(1))) {
                    throw new BackupException("La base del respaldo está dañada.");
                }
            }
            // Withdrawn documents too: their files are kept.
            try (ResultSet result =
                    statement.executeQuery("SELECT ruta_archivo FROM documentos")) {
                int missing = 0;
                while (result.next()) {
                    if (!found.contains(DataFolders.DOCUMENTS + '/' + result.getString(1))) {
                        missing++;
                    }
                }
                return missing;
            }
        } catch (SQLException e) {
            throw new BackupException("La base del respaldo no se puede abrir.");
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static Map<String, Path> documents(Path dataDirectory) throws IOException {
        Map<String, Path> documents = new TreeMap<>();
        Path root = dataDirectory.resolve(DataFolders.DOCUMENTS);
        if (!Files.isDirectory(root)) {
            return documents;
        }
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : (Iterable<Path>) paths::iterator) {
                if (Files.isSymbolicLink(path)) {
                    throw new BackupException("La carpeta de documentos tiene un enlace.");
                }
                // A .part file is a document still being written, or what a cut left of one.
                if (Files.isRegularFile(path) && !path.toString().endsWith(".part")) {
                    String name = dataDirectory.relativize(path).toString().replace('\\', '/');
                    if (name.indexOf('\n') >= 0 || name.indexOf('\r') >= 0) {
                        throw new BackupException("Hay un documento con un nombre no válido.");
                    }
                    documents.put(name, path);
                }
            }
        }
        return documents;
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
            out.write(buffer, 0, read);
            if (out.size() > MAX_MANIFEST) {
                throw BackupException.damaged();
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    record Digest(String hash, long size) {
    }

    /** Copies a stream, returning the SHA-256 and size of what went through. */
    static Digest copy(InputStream in, OutputStream out) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[64 * 1024];
        long size = 0;
        for (int read = in.read(buffer); read >= 0; read = in.read(buffer)) {
            digest.update(buffer, 0, read);
            out.write(buffer, 0, read);
            size += read;
        }
        return new Digest(HexFormat.of().formatHex(digest.digest()), size);
    }

    private static String hash(byte[] content) {
        return HexFormat.of().formatHex(sha256().digest(content));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static void deleteRecursively(Path root) throws IOException {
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
