package app.sayab.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.mc.SQLiteMCChacha20Config;

class DatabaseTest {

    private static final List<String> SENSITIVE = List.of(
            "Prueba 01", "555-000-0001", TestData.REASON_TEXT, TestData.DIAGNOSIS_TEXT);

    @TempDir
    Path directory;

    @Test
    void p001CorrectKeyOpensAndWrongKeyFails() throws Exception {
        TestData.seeded(directory).close();
        Path file = directory.resolve(Database.FILE_NAME);

        try (Database database = Database.open(file, TestData.databaseKey())) {
            assertEquals(List.of("10|"),
                    TestData.rows(database.connection(), "SELECT count(*) FROM pacientes"));
        }
        byte[] other = TestData.databaseKey();
        other[0] ^= 1;
        assertThrows(SQLException.class, () -> Database.open(file, other));
        assertThrows(IllegalArgumentException.class, () -> Database.open(file, new byte[0]));
        // Without a key the driver rejects the file as soon as it connects.
        assertThrows(SQLException.class,
                () -> DriverManager.getConnection("jdbc:sqlite:" + file).close());
    }

    @Test
    void p001NoPlaintextInDatabaseWalOrSharedMemoryFiles() throws Exception {
        // Checked while the connection is open, so that the log still holds the data.
        try (Database database = TestData.seeded(directory)) {
            Path file = directory.resolve(Database.FILE_NAME);
            Path wal = directory.resolve(Database.FILE_NAME + "-wal");
            Path shm = directory.resolve(Database.FILE_NAME + "-shm");
            assertTrue(Files.size(wal) > 0, "the write-ahead log must not be empty");
            assertTrue(Files.size(shm) > 0);
            for (Path path : List.of(file, wal, shm)) {
                for (String text : SENSITIVE) {
                    assertFalse(TestData.contains(path, text), path.getFileName() + ": " + text);
                }
                assertFalse(TestData.contains(path,
                        HexFormat.of().formatHex(TestData.databaseKey())));
            }
            try (Statement statement = database.connection().createStatement()) {
                statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
            }
            for (String text : SENSITIVE) {
                assertFalse(TestData.contains(file, text), "after checkpoint: " + text);
            }
        }
    }

    /** Control for the previous test: without a key the same search does find the text. */
    @Test
    void p001SearchFindsPlaintextInUnencryptedDatabase() throws Exception {
        Path file = directory.resolve("plain.db");
        try (Connection plain = DriverManager.getConnection("jdbc:sqlite:" + file);
                Statement statement = plain.createStatement()) {
            statement.execute("CREATE TABLE control (value TEXT)");
            statement.execute("INSERT INTO control VALUES ('Prueba 01')");
        }
        assertTrue(TestData.contains(file, "Prueba 01"));
    }

    @Test
    void p101NewDatabaseHasTheCurrentVersionAllTablesAndForeignKeys() throws Exception {
        try (InputStream resource = Database.class.getResourceAsStream(Database.SCHEMA_RESOURCE)) {
            assertArrayEquals(Files.readAllBytes(Path.of("db/esquema_v3.sql")),
                    resource.readAllBytes());
        }
        for (String migration : Database.MIGRATION_RESOURCES) {
            try (InputStream resource = Database.class.getResourceAsStream(migration)) {
                assertArrayEquals(Files.readAllBytes(Path.of("db" + migration)),
                        resource.readAllBytes());
            }
        }
        TestData.seeded(directory).close();
        try (Database database = Database.open(
                directory.resolve(Database.FILE_NAME), TestData.databaseKey())) {
            Connection connection = database.connection();
            assertEquals(List.of("6|"), TestData.rows(connection, "PRAGMA user_version"));
            assertEquals(List.of("alergias|", "antecedentes|", "backups|", "citas|",
                    "citas_reprogramaciones|", "configuracion|", "documentos|",
                    "gineco_obstetricos|", "notas|", "notas_aclaratorias|", "pacientes|",
                    "registro_actividad|", "signos_vitales|", "tamizajes|", "usuario|"),
                    TestData.rows(connection, "SELECT name FROM sqlite_schema"
                            + " WHERE type = 'table' ORDER BY name"));
            assertEquals(List.of("1|"), TestData.rows(connection, "PRAGMA foreign_keys"));
            assertEquals(List.of("1|"), TestData.rows(connection, "PRAGMA recursive_triggers"));
            assertEquals(List.of(), TestData.rows(connection, "PRAGMA foreign_key_check"));
            try (Statement statement = connection.createStatement()) {
                assertThrows(SQLException.class, () -> statement.execute(
                        "INSERT INTO alergias (paciente_id, sustancia) VALUES (999, 'x')"));
            }
        }
    }

    @Test
    void p101OtherSchemaVersionsAreRejectedWithoutExposingData() throws Exception {
        Path file = directory.resolve(Database.FILE_NAME);
        for (int version : new int[] {0, 2, 7}) {
            Files.deleteIfExists(file);
            try (Database database = TestData.seeded(directory);
                    Statement statement = database.connection().createStatement()) {
                statement.execute("PRAGMA user_version = " + version);
            }
            Database.SchemaVersionException error = assertThrows(
                    Database.SchemaVersionException.class,
                    () -> Database.open(file, TestData.databaseKey()));
            assertEquals("Unsupported database version " + version + ", expected 6",
                    error.getMessage());
            // SQLite removes the log only when the last connection closes.
            assertFalse(Files.exists(directory.resolve(Database.FILE_NAME + "-wal")));
        }
    }

    /** A trigger message is a fixed text, so it cannot carry clinical data (RNF-03). */
    @Test
    void p110TriggerMessagesAreFixedTexts() throws Exception {
        String schema = Files.readString(Path.of("db/esquema_v3.sql"))
                + Files.readString(Path.of("db/migracion_v4.sql"))
                + Files.readString(Path.of("db/migracion_v5.sql"))
                + Files.readString(Path.of("db/migracion_v6.sql"));
        long raises = Pattern.compile("RAISE\\(").matcher(schema).results().count();
        long literals = Pattern.compile("RAISE\\(ABORT, '[^'|]*'\\)").matcher(schema)
                .results().count();
        assertTrue(raises > 0);
        assertEquals(raises, literals);
    }

    /** The key is used as it is: the key derivation of the driver is not applied to it. */
    @Test
    void databaseKeyIsUsedRaw() throws Exception {
        TestData.seeded(directory).close();
        String url = "jdbc:sqlite:" + directory.resolve(Database.FILE_NAME);

        SQLiteMCChacha20Config.getDefault().setKdfIter(1)
                .withRawUnsaltedKey(TestData.databaseKey()).build().createConnection(url)
                .close();
        String hex = HexFormat.of().formatHex(TestData.databaseKey());
        assertThrows(SQLException.class, () -> SQLiteMCChacha20Config.getDefault()
                .withKey(hex).build().createConnection(url).close());
    }
}
