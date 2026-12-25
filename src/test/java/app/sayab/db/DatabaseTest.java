package app.sayab.db;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.mc.SQLiteMCChacha20Config;

class DatabaseTest {

    private static final List<String> SENSITIVE = List.of(
            "Prueba 01", "555-000-0001", SampleData.REASON_TEXT, SampleData.DIAGNOSIS_TEXT);

    @TempDir
    Path directory;

    @Test
    void p001CorrectPasswordOpensAndWrongPasswordFails() throws Exception {
        TestData.seeded(directory).close();
        Path file = directory.resolve(Database.FILE_NAME);

        try (Database database = Database.open(file, TestData.password())) {
            assertEquals(List.of("10|"),
                    TestData.rows(database.connection(), "SELECT count(*) FROM pacientes"));
        }
        assertThrows(SQLException.class,
                () -> Database.open(file, "otra-clave".toCharArray()));
        assertThrows(IllegalArgumentException.class, () -> Database.open(file, new char[0]));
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
                assertFalse(TestData.contains(path, new String(TestData.password())));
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
    void p002SchemaIsAppliedUnchangedWithForeignKeysActive() throws Exception {
        try (InputStream resource = Database.class.getResourceAsStream(Database.SCHEMA_RESOURCE)) {
            assertArrayEquals(Files.readAllBytes(Path.of("db/esquema_kanara_v2.sql")),
                    resource.readAllBytes());
        }
        TestData.seeded(directory).close();
        try (Database database = Database.open(
                directory.resolve(Database.FILE_NAME), TestData.password())) {
            Connection connection = database.connection();
            assertEquals(List.of(
                    "index|idx_actividad_fecha|", "index|idx_actividad_usuario|",
                    "index|idx_alergias_paciente|", "index|idx_antecedentes_paciente|",
                    "index|idx_citas_fecha|", "index|idx_citas_no_traslape|",
                    "index|idx_citas_paciente|", "index|idx_consultas_fecha|",
                    "index|idx_consultas_paciente|", "index|idx_documentos_paciente|",
                    "index|idx_pacientes_fecha_registro|", "index|idx_pacientes_nombre|",
                    "index|idx_pacientes_sexo|", "table|alergias|", "table|antecedentes|",
                    "table|backups|", "table|citas|", "table|consultas|", "table|documentos|",
                    "table|ficha_clinica|", "table|notas_correccion|", "table|pacientes|",
                    "table|registro_actividad|", "table|sesiones|", "table|signos_vitales|",
                    "table|usuarios|", "trigger|trg_consultas_bloquear_delete_cerrada|",
                    "trigger|trg_consultas_bloquear_update_cerrada|",
                    "view|vista_pacientes_resumen|"),
                    TestData.rows(connection, "SELECT type, name FROM sqlite_schema"
                            + " WHERE name NOT LIKE 'sqlite_%' ORDER BY type, name"));
            assertEquals(List.of("1|"), TestData.rows(connection, "PRAGMA foreign_keys"));
            assertEquals(List.of(), TestData.rows(connection, "PRAGMA foreign_key_check"));
            try (Statement statement = connection.createStatement()) {
                assertThrows(SQLException.class, () -> statement.execute(
                        "INSERT INTO citas (paciente_id, medico_id, fecha, hora_inicio)"
                                + " VALUES (999, 1, '2026-12-23', '18:00')"));
            }
        }
    }

    @Test
    void p003ClosedConsultationRejectsUpdateAndDelete() throws Exception {
        try (Database database = TestData.seeded(directory);
                Statement statement = database.connection().createStatement()) {
            String select = "SELECT * FROM consultas WHERE id = 1";
            List<String> before = TestData.rows(database.connection(), select);

            assertThrows(SQLException.class, () -> statement.executeUpdate(
                    "UPDATE consultas SET diagnostico = 'x' WHERE id = 1"));
            assertThrows(SQLException.class, () -> statement.executeUpdate(
                    "UPDATE consultas SET estado = 'abierta', fecha_cierre = NULL,"
                            + " firmada_por = NULL WHERE id = 1"));
            assertThrows(SQLException.class,
                    () -> statement.executeUpdate("DELETE FROM consultas WHERE id = 1"));
            assertEquals(before, TestData.rows(database.connection(), select));
        }
    }

    @Test
    void p003ClosedConsultationRejectsReplaceAndUpsert() throws Exception {
        TestData.seeded(directory).close();
        // A reopened connection, to check that the pragma is set on every connection.
        try (Database database = Database.open(
                        directory.resolve(Database.FILE_NAME), TestData.password());
                Statement statement = database.connection().createStatement()) {
            assertEquals(List.of("1|"),
                    TestData.rows(database.connection(), "PRAGMA recursive_triggers"));
            String select = "SELECT * FROM consultas ORDER BY id";
            List<String> before = TestData.rows(database.connection(), select);
            String values = " (id, paciente_id, medico_id, diagnostico) VALUES (1, 1, 1, 'x')";

            for (String sql : List.of(
                    "INSERT OR REPLACE INTO consultas" + values,
                    "REPLACE INTO consultas" + values,
                    "INSERT INTO consultas" + values
                            + " ON CONFLICT(id) DO UPDATE SET diagnostico = 'x'",
                    "UPDATE OR REPLACE consultas SET id = 1 WHERE id = 2")) {
                SQLException error =
                        assertThrows(SQLException.class, () -> statement.executeUpdate(sql), sql);
                assertTrue(error.getMessage().contains("consulta cerrada"), sql);
                assertEquals(before, TestData.rows(database.connection(), select), sql);
            }
        }
    }

    /** Control for the previous test: without the pragma the closed row is overwritten. */
    @Test
    void p003ReplaceOverwritesClosedConsultationWithoutRecursiveTriggers() throws Exception {
        try (Database database = TestData.seeded(directory);
                Statement statement = database.connection().createStatement()) {
            statement.execute("PRAGMA recursive_triggers = OFF");
            statement.executeUpdate("REPLACE INTO consultas (id, paciente_id, medico_id)"
                    + " VALUES (1, 1, 1)");
            assertEquals(List.of("abierta|"), TestData.rows(database.connection(),
                    "SELECT estado FROM consultas WHERE id = 1"));
        }
    }

    @Test
    void databaseKeyIsDerivedWithTheConfiguredIterations() throws Exception {
        TestData.seeded(directory).close();
        String url = "jdbc:sqlite:" + directory.resolve(Database.FILE_NAME);
        String key = new String(TestData.password());

        assertEquals(600_000, Database.KDF_ITERATIONS);
        // The library default, 64 007 iterations, derives a different key.
        assertThrows(SQLException.class, () -> SQLiteMCChacha20Config.getDefault()
                .withKey(key).build().createConnection(url).close());
        SQLiteMCChacha20Config.getDefault().setKdfIter(600_000)
                .withKey(key).build().createConnection(url).close();
    }

    @Test
    void p003OpenConsultationAcceptsUpdateAndDelete() throws Exception {
        try (Database database = TestData.seeded(directory);
                Statement statement = database.connection().createStatement()) {
            assertEquals(1, statement.executeUpdate(
                    "UPDATE consultas SET diagnostico = 'x' WHERE id = 2"));
            assertEquals(1, statement.executeUpdate("DELETE FROM consultas WHERE id = 2"));
        }
    }

    @Test
    void sampleDataHasTheRequestedSize() throws IOException, SQLException {
        try (Database database = TestData.seeded(directory)) {
            assertEquals(List.of("10|15|2|1|"), TestData.rows(database.connection(),
                    "SELECT (SELECT count(*) FROM pacientes), (SELECT count(*) FROM citas),"
                            + " (SELECT count(*) FROM consultas),"
                            + " (SELECT count(*) FROM documentos)"));
            assertEquals(List.of("15|"), TestData.rows(database.connection(),
                    "SELECT count(*) FROM citas"
                            + " WHERE fecha BETWEEN '2026-12-21' AND '2026-12-27'"));
        }
    }
}
