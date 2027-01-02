package app.sayab.backup;

import app.sayab.db.Database;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes version 2 backups, with the documents inside, as Sayab did before D-054. */
final class LegacyBackups {

    private LegacyBackups() {
    }

    /**
     * A version 2 backup in the folder, recorded as one that reached it. Made from the data as
     * they are, without verifying anything.
     */
    static Path write(Path folder, Session session, DataFolders folders, Clock clock)
            throws Exception {
        Instant now = clock.instant();
        Path copy = Files.createTempFile("sayab-copia", ".db");
        Path target = folder.resolve("Sayab-" + DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmm")
                .format(now.atZone(clock.getZone())) + ".sayabbak");
        try (OpenedKeys keys = session.keys()) {
            byte[] databaseKey = keys.databaseKey();
            session.clinic().backups().whileClosed(databaseKey,
                    file -> Files.write(copy, Files.readAllBytes(file)));
            byte[] salt = new byte[BackupFormat.SALT_LENGTH];
            new java.security.SecureRandom().nextBytes(salt);
            BackupFormat.Header header = new BackupFormat.Header(BackupFormat.WITH_DOCUMENTS,
                    now, Database.SCHEMA_VERSION, salt, keys.keyFile());
            StringBuilder manifest = new StringBuilder("sayab-backup 2\n");
            try (OutputStream file = Files.newOutputStream(target);
                    ZipOutputStream zip = new ZipOutputStream(BackupFormat.encrypting(file,
                            header, keys.backupFileKey(salt)))) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                add(zip, manifest, Database.FILE_NAME, Files.readAllBytes(copy));
                add(zip, manifest, Archive.KEYS, header.keyFile());
                Path documents = folders.data().resolve(DataFolders.DOCUMENTS);
                if (Files.isDirectory(documents)) {
                    List<Path> files;
                    try (Stream<Path> listed = Files.list(documents)) {
                        files = listed.sorted().toList();
                    }
                    for (Path document : files) {
                        add(zip, manifest, DataFolders.DOCUMENTS + "/" + document.getFileName(),
                                Files.readAllBytes(document));
                    }
                }
                zip.putNextEntry(new ZipEntry(Archive.MANIFEST));
                zip.write(manifest.toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } finally {
            Files.deleteIfExists(copy);
        }
        record(session, folders, target, now);
        return target;
    }

    // The column that tells it holds documents keeps the value it had by default.
    private static void record(Session session, DataFolders folders, Path file, Instant now)
            throws Exception {
        try (OpenedKeys keys = session.keys();
                Database database = Database.open(
                        folders.data().resolve(Database.FILE_NAME), keys.databaseKey());
                var statement = database.connection().prepareStatement("INSERT INTO backups"
                        + " (tipo, destino, ruta_archivo, verificacion, estado, tamano_bytes,"
                        + " hash_integridad, version_esquema, fecha)"
                        + " VALUES ('manual', 'carpeta', ?, 'correcta', 'completado', ?, ?, 6,"
                        + " ?)")) {
            statement.setString(1, file.toString());
            statement.setLong(2, Files.size(file));
            statement.setString(3, hash(Files.readAllBytes(file)));
            statement.setString(4, DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                    .withZone(java.time.ZoneOffset.UTC).format(now));
            statement.executeUpdate();
        }
    }

    private static void add(ZipOutputStream zip, StringBuilder manifest, String name,
            byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
        manifest.append("file ").append(hash(content)).append(' ').append(content.length)
                .append(' ').append(name).append('\n');
    }

    private static String hash(byte[] content) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
