package app.sayab.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.sayab.TestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionTest {

    @TempDir
    Path directory;

    @Test
    void createsTheDatabaseAndLoadsItsData() throws Exception {
        Session session = Session.open(directory, TestData.password(), TestData.TODAY);
        try (Database database = session.database()) {
            assertEquals(10, session.data().patients().size());
            assertEquals(1, TestData.rows(database.connection(), "SELECT 1").size());
        }
    }

    @Test
    void wrongPasswordIsNotReportedAsALoadFailure() throws Exception {
        TestData.seeded(directory).close();

        assertThrows(SQLException.class, () -> Session.open(
                directory, "otra-clave".toCharArray(), TestData.TODAY));
    }

    @Test
    void failedLoadClosesTheConnectionWithoutExposingData() throws Exception {
        try (Database database = TestData.seeded(directory);
                Statement statement = database.connection().createStatement()) {
            statement.execute("DROP TABLE documentos");
        }

        Session.DataLoadException error = assertThrows(Session.DataLoadException.class,
                () -> Session.open(directory, TestData.password(), TestData.TODAY));

        assertEquals("The data could not be loaded", error.getMessage());
        // SQLite removes the log only when the last connection closes.
        assertFalse(Files.exists(directory.resolve(Database.FILE_NAME + "-wal")));
    }
}
