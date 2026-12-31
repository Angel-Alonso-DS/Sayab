package app.sayab.security;

import app.sayab.TestData;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/** Each test starts with the first start done and no session open. */
abstract class AccessTestBase {

    static final String USER = "usuaria";
    static final Profile.Doctor DOCTOR =
            new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000");
    static final String PASSWORD = "frase de prueba uno";
    static final String NEW_PASSWORD = "frase de prueba dos";

    /** A clock that the test moves. */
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
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    final TestClock clock = new TestClock();

    @TempDir
    Path directory;

    Access access;
    String code;
    /** Kept only to open the database from the tests. */
    byte[] databaseKey;

    @BeforeEach
    void firstStart() {
        access = new Access(directory, clock);
        Access.FirstStart start =
                access.prepareFirstStart(DOCTOR, USER, PASSWORD.toCharArray());
        code = new String(start.recoveryCode());
        try (Session session = start.commit()) {
            databaseKey = session.databaseKey();
        }
    }

    final Session login(String password) {
        return access.login(USER, password.toCharArray());
    }

    final List<String> rows(String sql) throws SQLException, IOException {
        try (Database database =
                Database.open(directory.resolve(Database.FILE_NAME), databaseKey)) {
            return TestData.rows(database.connection(), sql);
        }
    }

    /** The actions of the audit log, oldest first. */
    final List<String> actions() throws SQLException, IOException {
        return rows("SELECT accion FROM registro_actividad ORDER BY id");
    }

    final Path main() {
        return directory.resolve(KeyFile.NAME);
    }

    final Path copy() {
        return directory.resolve(KeyFile.COPY_NAME);
    }

    static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static long generation(Path keyFile) throws IOException {
        return java.nio.ByteBuffer.wrap(Files.readAllBytes(keyFile)).getLong(10);
    }
}
