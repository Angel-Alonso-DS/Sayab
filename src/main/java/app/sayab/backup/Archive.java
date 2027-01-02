package app.sayab.backup;

import app.sayab.clinic.DocumentLog;
import app.sayab.db.Database;
import app.sayab.documents.Documents;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The content of a backup: a ZIP with the encrypted database, the key file, the list of the
 * documents that the database expects and a manifest with their SHA-256. Version 2 held the
 * documents themselves in place of the list. Everything is read and written as a stream; the plaintext ZIP is
 * never written to disk.
 */
final class Archive {

    static final String KEYS = "sayab.keys";
    private static final String KEYS_COPY = "sayab.keys.2";
    static final String MANIFEST = "manifest.txt";
    static final String LIST = "documentos.txt";
    private static final String MANIFEST_HEADER = "sayab-backup ";
    private static final int MAX_MANIFEST = 16 * 1024 * 1024;

    private Archive() {
    }

    /** Writes a new version 3 file, which must not exist. */
    static void write(Path target, BackupFormat.Header header, OpenedKeys keys,
            Path databaseCopy, List<DocumentLog.Expected> documents) throws IOException {
        StringBuilder manifest =
                new StringBuilder(MANIFEST_HEADER).append(header.version()).append('\n');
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
            try (InputStream in = new java.io.ByteArrayInputStream(
                    list(documents).getBytes(StandardCharsets.UTF_8))) {
                add(zip, manifest, LIST, in);
            }
            zip.putNextEntry(new ZipEntry(MANIFEST));
            zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    /** One line per document: its id, the expected size of its file and the name of it. */
    static String list(List<DocumentLog.Expected> documents) {
        StringBuilder list = new StringBuilder();
        for (DocumentLog.Expected document : documents) {
            if (Documents.isFileName(document.fileName())) {
                list.append(document.id()).append(' ')
                        .append(Documents.storedSize(document.size())).append(' ')
                        .append(document.fileName()).append('\n');
            }
        }
        return list.toString();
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
     * @return how many documents of that database have no file in a version 2 backup; a
     *     version 3 one never holds them, and its list must be that of its database
     */
    static int extract(Path backup, OpenedKeys keys, Path into, boolean everything)
            throws IOException {
        Map<String, String> found = new HashMap<>();
        String manifest = null;
        String list = null;
        int version;
        try (InputStream file = new BufferedInputStream(Files.newInputStream(backup))) {
            BackupFormat.Header header = BackupFormat.Header.read(file);
            version = header.version();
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
                    Digest digest;
                    if (name.equals(LIST) && version == BackupFormat.VERSION && list == null) {
                        list = text(zip);
                        byte[] bytes = list.getBytes(StandardCharsets.UTF_8);
                        digest = new Digest(hash(bytes), bytes.length);
                    } else {
                        Path target = target(into, name, version);
                        boolean write = everything || name.equals(Database.FILE_NAME);
                        if (write) {
                            Files.createDirectories(target.getParent());
                        }
                        try (OutputStream out = write
                                ? Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)
                                : OutputStream.nullOutputStream()) {
                            digest = copy(zip, out);
                        }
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
        check(manifest, version, found);
        int missing = checkDatabase(into.resolve(Database.FILE_NAME), keys, found.keySet(),
                version == BackupFormat.VERSION ? list : null);
        if (everything) {
            Files.createDirectories(into.resolve(DataFolders.DOCUMENTS));
            Files.copy(into.resolve(KEYS), into.resolve(KEYS_COPY));
        }
        return missing;
    }

    /** Only the expected kinds of files, and never outside the folder. */
    private static Path target(Path into, String name, int version) throws BackupException {
        Path target = into.resolve(name).normalize();
        boolean document = version == BackupFormat.WITH_DOCUMENTS
                && name.startsWith(DataFolders.DOCUMENTS + "/")
                && target.startsWith(into.resolve(DataFolders.DOCUMENTS));
        if (!document && !name.equals(Database.FILE_NAME) && !name.equals(KEYS)) {
            throw BackupException.damaged();
        }
        return target;
    }

    private static void check(String manifest, int version, Map<String, String> found)
            throws BackupException {
        String first = MANIFEST_HEADER + version + "\n";
        if (manifest == null || !manifest.startsWith(first)
                || !found.containsKey(Database.FILE_NAME) || !found.containsKey(KEYS)
                || found.containsKey(LIST) != (version == BackupFormat.VERSION)) {
            throw BackupException.damaged();
        }
        Map<String, String> listed = new HashMap<>();
        for (String line : manifest.substring(first.length()).split("\n")) {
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
     * The database opens and is whole. Without a {@code list}, returns how many of its
     * documents are not among the files; with one, it must be that of the database.
     */
    private static int checkDatabase(Path file, OpenedKeys keys, Set<String> found,
            String list) throws IOException {
        byte[] key = keys.databaseKey();
        try (Database database = Database.open(file, key);
                Statement statement = database.connection().createStatement()) {
            try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equals(result.getString(1))) {
                    throw new BackupException("La base del respaldo está dañada.");
                }
            }
            // Withdrawn documents too: their files are kept.
            try (ResultSet result = statement.executeQuery("SELECT id, ruta_archivo,"
                    + " coalesce(tamano_bytes, 0) FROM documentos ORDER BY id")) {
                int missing = 0;
                List<DocumentLog.Expected> documents = new ArrayList<>();
                while (result.next()) {
                    documents.add(new DocumentLog.Expected(result.getLong(1),
                            result.getString(2), result.getLong(3), ""));
                    if (!found.contains(DataFolders.DOCUMENTS + '/' + result.getString(2))) {
                        missing++;
                    }
                }
                if (list == null) {
                    return missing;
                }
                if (!list.equals(list(documents))) {
                    throw BackupException.damaged();
                }
                return 0;
            }
        } catch (SQLException e) {
            throw new BackupException("La base del respaldo no se puede abrir.");
        } finally {
            Arrays.fill(key, (byte) 0);
        }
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
