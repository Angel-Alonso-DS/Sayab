package app.sayab.documents;

import app.sayab.TestData;
import app.sayab.backup.DataFolders;
import app.sayab.clinic.Notes;
import app.sayab.clinic.Patients;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import app.sayab.security.Access;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** An installation with an open session and one patient. */
abstract class DocumentsTestBase {

    static final String USER = "usuaria";
    static final String PASSWORD = "frase de prueba uno";
    static final String MARKER = "MARCADOR-CLINICO-FICTICIO";
    static final String ORIGINAL = "estudio-de-paciente-prueba.pdf";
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
    Access access;
    Session session;
    Documents documents;
    long patient;

    static DataFolders foldersAt(Path root) {
        return DataFolders.resolve(Map.of("SAYAB_HOME", root.toString()), "Linux", root);
    }

    @BeforeEach
    void install() throws Exception {
        folders = foldersAt(temporary.resolve("sayab"));
        access = new Access(folders.data(), clock);
        session = access.prepareFirstStart(
                new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"), USER,
                PASSWORD.toCharArray()).commit();
        documents = Documents.open(session, folders);
        patient = newPatient("Paciente", "555-000-0001");
    }

    @AfterEach
    void closeSession() {
        session.close();
    }

    final long newPatient(String name, String phone) {
        return session.clinic().patients().create(new Patients.Data(name, "Prueba", null,
                Patients.Sex.F, LocalDate.of(1973, 1, 1), Patients.BloodGroup.UNKNOWN, phone,
                null, null, null)).id();
    }

    final long draft(long patientId) {
        long note = session.clinic().notes().start(patientId);
        session.clinic().notes().saveDraft(note, new Notes.Content("Motivo ficticio",
                null, null, null, "Exploración ficticia", null,
                "Diagnóstico ficticio", "Tratamiento ficticio", "Plan ficticio", null));
        return note;
    }

    /** A PDF by its signature, with the marker inside. */
    static byte[] pdf(int length) {
        byte[] bytes = new byte[length];
        new SecureRandom().nextBytes(bytes);
        byte[] start = ("%PDF-1.7 " + MARKER).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(start, 0, bytes, 0, start.length);
        return bytes;
    }

    /** A file as chosen by the doctor, outside the folders of Sayab. */
    final Path chosen(String name, byte[] content) throws IOException {
        Path folder = Files.createDirectories(temporary.resolve("elegidos"));
        return Files.write(folder.resolve(name), content);
    }

    final Path stored(long id) {
        return folders.data().resolve("documents")
                .resolve(session.clinic().documentLog().find(id).fileName());
    }

    static List<Path> files(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.walk(folder)) {
            return paths.filter(Files::isRegularFile).sorted().toList();
        }
    }

    /** No file under the folder holds the text, nor is named with the original name. */
    static void assertNothingInClear(Path folder) throws IOException {
        for (Path file : files(folder)) {
            // The index of the write-ahead log holds no content, and Windows locks it while the
            // database is open.
            if (file.toString().endsWith("-shm")) {
                continue;
            }
            if (TestData.contains(file, MARKER) || file.toString().contains(ORIGINAL)) {
                throw new AssertionError("In clear: " + file);
            }
        }
    }

    /** A statement run beside the session, to read or to tamper with the database. */
    final List<String> sql(String statement) throws SQLException, IOException {
        try (OpenedKeys keys = session.keys();
                Database database = Database.open(
                        folders.data().resolve(Database.FILE_NAME), keys.databaseKey())) {
            if (statement.startsWith("SELECT")) {
                return TestData.rows(database.connection(), statement);
            }
            try (Statement s = database.connection().createStatement()) {
                s.execute(statement);
            }
            return List.of();
        }
    }
}
