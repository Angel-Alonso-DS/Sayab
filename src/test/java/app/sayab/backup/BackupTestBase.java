package app.sayab.backup;

import app.sayab.TestData;
import app.sayab.clinic.BackupLog;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import app.sayab.security.Access;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each test starts with an installation under its own root, an open session, a chosen backup
 * folder and one patient and document. It is 2026-03-11, 10:00 local time (UTC-6).
 */
abstract class BackupTestBase {

    static final String USER = "usuaria";
    static final String PASSWORD = "frase de prueba uno";
    static final String DOCUMENT = "documents/estudio-ficticio.pdf";
    static final String FIRST_NAME = "Sayab-2026-03-11-1000.sayabbak";

    static final class TestClock extends Clock {

        private Instant now = Instant.parse("2026-03-11T16:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.ofHours(-6);
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    final TestClock clock = new TestClock();

    @TempDir
    Path temporary;

    DataFolders folders;
    Path chosen;
    Access access;
    Session session;
    Backups backups;
    String code;

    static DataFolders foldersAt(Path root) {
        return DataFolders.resolve(Map.of("SAYAB_HOME", root.toString()), "Linux", root);
    }

    @BeforeEach
    void install() throws Exception {
        folders = foldersAt(temporary.resolve("sayab"));
        chosen = temporary.resolve("Sayab Respaldos");
        access = new Access(folders.data(), clock);
        Access.FirstStart start = access.prepareFirstStart(
                new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"), USER,
                PASSWORD.toCharArray());
        code = new String(start.recoveryCode());
        session = start.commit();
        session.clinic().patients().createIncomplete("Paciente Prueba", "555-000-0001");
        Files.createDirectories(folders.data().resolve("documents"));
        Files.writeString(folders.data().resolve(DOCUMENT), "%PDF- documento ficticio");
        backups = new Backups(session, folders, clock);
        backups.chooseFolder(chosen);
    }

    @AfterEach
    void closeSession() {
        session.close();
    }

    final Backups.Result backUp() throws BackupException {
        return backups.create(BackupLog.Kind.MANUAL);
    }

    final Path newest() throws BackupException {
        return backUp().folderFile().orElseThrow();
    }

    static List<String> names(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    /** Rows of the database, read with a connection of the test beside the open one. */
    final List<String> rows(String sql) throws SQLException, IOException {
        return rows(folders.data(), sql);
    }

    final List<String> rows(Path data, String sql) throws SQLException, IOException {
        try (OpenedKeys keys = session.keys();
                Database database =
                        Database.open(data.resolve(Database.FILE_NAME), keys.databaseKey())) {
            return TestData.rows(database.connection(), sql);
        }
    }

    static Map<String, Integer> contents(Path folder) throws IOException {
        Map<String, Integer> contents = new HashMap<>();
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                contents.put(folder.relativize(file).toString().replace('\\', '/'),
                        java.util.Arrays.hashCode(Files.readAllBytes(file)));
            }
        }
        return contents;
    }

    static byte[] random(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        return bytes;
    }
}
