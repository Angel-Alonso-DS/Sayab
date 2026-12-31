package app.sayab.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.sayab.TestData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.mc.SQLiteMCChacha20Config;

/** P3-11, P4-10 and D-036: from the former schema versions to the current one. */
class MigrationTest {

    private static final String SCHEMA = "SELECT type, name, sql FROM sqlite_schema"
            + " WHERE type IN ('index', 'trigger') ORDER BY type, name";

    @TempDir
    Path directory;

    private Path file;

    /** A database of version 3, as P2 left it, with the fictitious data and an audit log. */
    @BeforeEach
    void createVersion3() throws Exception {
        file = directory.resolve(Database.FILE_NAME);
        try (Connection connection = raw(file);
                Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode = WAL");
            statement.executeUpdate(Files.readString(Path.of("db/esquema_v3.sql")));
            TestData.insert(connection, directory);
            statement.executeUpdate("INSERT INTO registro_actividad (id, accion, entidad,"
                    + " entidad_id, campo, fecha) VALUES"
                    + " (3, 'crear_paciente', 'paciente', 1, NULL, '2026-03-01 10:00:00'),"
                    + " (8, 'editar_paciente', 'paciente', 1, 'telefono',"
                    + " '2026-03-02 10:00:00')");
        }
    }

    private static Connection raw(Path file) throws SQLException {
        return SQLiteMCChacha20Config.getDefault()
                .withRawUnsaltedKey(TestData.databaseKey()).build()
                .createConnection("jdbc:sqlite:" + file);
    }

    private static List<String> contents(Connection connection) throws SQLException {
        List<String> all = new ArrayList<>();
        for (String table : TestData.rows(connection,
                "SELECT name FROM sqlite_schema WHERE type = 'table' ORDER BY name")) {
            String name = table.substring(0, table.length() - 1);
            // usuario gets a column; its former ones are compared.
            String columns = name.equals("usuario")
                    ? "id, nombre, cedula_profesional, creado_en, actualizado_en" : "*";
            all.add(name);
            all.addAll(TestData.rows(connection,
                    "SELECT " + columns + " FROM " + name + " ORDER BY 1"));
        }
        return all;
    }

    private Database migrate() throws Exception {
        return Database.open(file, TestData.databaseKey());
    }

    @Test
    void p311KeepsRowsIdsIndexesAndTriggers() throws Exception {
        List<String> rows;
        List<String> schema;
        try (Connection connection = raw(file)) {
            rows = contents(connection);
            schema = TestData.rows(connection, SCHEMA);
        }

        try (Database database = migrate()) {
            Connection connection = database.connection();
            assertEquals(List.of("6|"), TestData.rows(connection, "PRAGMA user_version"));
            assertEquals(rows, contents(connection));
            assertEquals(schema, TestData.rows(connection, SCHEMA));
            assertEquals(List.of("null|"),
                    TestData.rows(connection, "SELECT usuario FROM usuario"));
        }
        // Reopening does not migrate again.
        migrate().close();
    }

    @Test
    void p311AMigratedDatabaseIsLikeANewOne() throws Exception {
        String everything = "SELECT type, name, sql FROM sqlite_schema ORDER BY type, name";
        Path fresh = directory.resolve("nueva.db");
        try (Database migrated = migrate();
                Database created = Database.create(fresh, TestData.databaseKey())) {
            assertEquals(TestData.rows(created.connection(), everything),
                    TestData.rows(migrated.connection(), everything));
        }
    }

    @Test
    void p311RulesStillHoldAndTheNewActionsAreAccepted() throws Exception {
        try (Database database = migrate();
                Statement statement = database.connection().createStatement()) {
            for (String refused : List.of(
                    // A closed note is neither changed nor deleted.
                    "UPDATE notas SET motivo = 'otro' WHERE id = 1",
                    "DELETE FROM notas WHERE id = 1",
                    // Appointments do not overlap.
                    "INSERT INTO citas (paciente_id, inicio, duracion_min)"
                            + " SELECT 2, inicio, 50 FROM citas WHERE id = 1",
                    "DELETE FROM pacientes WHERE id = 1",
                    "UPDATE registro_actividad SET fecha = fecha WHERE id = 3",
                    "DELETE FROM registro_actividad WHERE id = 3",
                    "INSERT OR REPLACE INTO registro_actividad (id, accion)"
                            + " VALUES (3, 'acceso')",
                    "INSERT INTO registro_actividad (accion) VALUES ('otra')",
                    "INSERT INTO registro_actividad (usuario_id, accion) VALUES (2, 'acceso')")) {
                assertThrows(SQLException.class, () -> statement.executeUpdate(refused),
                        refused);
            }
            for (String action : List.of("cambiar_contrasena", "recuperar_acceso",
                    "regenerar_codigo", "editar_perfil", "eliminar_respaldo")) {
                statement.executeUpdate(
                        "INSERT INTO registro_actividad (accion) VALUES ('" + action + "')");
            }
        }
    }

    /** A database that P3 left at version 4, with rows of the actions it added. */
    @Test
    void p410FromVersion4KeepingItsRows() throws Exception {
        List<String> rows;
        try (Connection connection = raw(file);
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(Files.readString(Path.of("db/migracion_v4.sql")));
            statement.executeUpdate("UPDATE usuario SET usuario = 'usuaria'");
            statement.executeUpdate("INSERT INTO registro_actividad (id, accion, fecha) VALUES"
                    + " (20, 'editar_perfil', '2026-03-03 10:00:00')");
            rows = contents(connection);
        }

        try (Database database = migrate()) {
            assertEquals(List.of("6|"),
                    TestData.rows(database.connection(), "PRAGMA user_version"));
            assertEquals(rows, contents(database.connection()));
            assertEquals(List.of("usuaria|"),
                    TestData.rows(database.connection(), "SELECT usuario FROM usuario"));
        }
    }

    /** A database that P4 left at version 5, with rows in the rebuilt table. */
    @Test
    void d036FromVersion5KeepingTheBackupRows() throws Exception {
        String rows = "SELECT * FROM backups ORDER BY id";
        List<String> before;
        try (Connection connection = raw(file);
                Statement statement = connection.createStatement()) {
            statement.executeUpdate(Files.readString(Path.of("db/migracion_v4.sql")));
            statement.executeUpdate(Files.readString(Path.of("db/migracion_v5.sql")));
            statement.executeUpdate("INSERT INTO backups (id, tipo, destino, ruta_archivo,"
                    + " verificacion, tamano_bytes, hash_integridad, version_esquema, fecha)"
                    + " VALUES (7, 'manual', 'carpeta', 'respaldo-ficticio', 'correcta', 10,"
                    + " 'x', 5, '2026-03-03 10:00:00')");
            before = TestData.rows(connection, rows);
        }

        try (Database database = migrate()) {
            assertEquals(List.of("6|"),
                    TestData.rows(database.connection(), "PRAGMA user_version"));
            assertEquals(before, TestData.rows(database.connection(), rows));
            try (Statement statement = database.connection().createStatement()) {
                statement.executeUpdate("UPDATE backups SET verificacion = 'incompleta'");
                assertThrows(SQLException.class, () -> statement.executeUpdate(
                        "UPDATE backups SET verificacion = 'otra'"));
            }
        }
    }

    private void refusedAndLeftAsItWas(String damage) throws Exception {
        try (Connection connection = raw(file);
                Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = OFF");
            statement.execute("PRAGMA ignore_check_constraints = ON");
            statement.executeUpdate(damage);
        }

        assertThrows(SQLException.class, this::migrate);

        try (Connection connection = raw(file)) {
            assertEquals(List.of("3|"), TestData.rows(connection, "PRAGMA user_version"));
            assertEquals(List.of("0|"), TestData.rows(connection,
                    "SELECT count(*) FROM pragma_table_info('usuario') WHERE name = 'usuario'"));
            assertEquals(List.of("2|"), TestData.rows(connection,
                    "SELECT count(*) FROM registro_actividad"));
        }
    }

    @Test
    void p311ABrokenForeignKeyStopsTheMigration() throws Exception {
        refusedAndLeftAsItWas(
                "INSERT INTO alergias (paciente_id, sustancia) VALUES (999, 'x')");
    }

    @Test
    void p311AFailedIntegrityCheckStopsTheMigration() throws Exception {
        refusedAndLeftAsItWas("UPDATE configuracion SET duracion_cita_min = -1");
    }
}
