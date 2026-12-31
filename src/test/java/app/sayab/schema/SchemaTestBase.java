package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.db.Database;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * Rules of the schema, tested with SQL on an encrypted database. Each test starts with the doctor,
 * an active patient (1) and a patient with incomplete data (2).
 */
abstract class SchemaTestBase {

    static final String SIGNATURE = "firmada_por = 1, firmante_nombre = 'Médica Prueba',"
            + " firmante_cedula = 'CEDULA-PRUEBA-000'";
    static final String CLOSE = "estado = 'cerrada', cerrada_en = '2026-03-11 10:00:00',"
            + " hash_contenido = 'hash', " + SIGNATURE;

    @TempDir
    Path directory;

    private Database database;
    private Statement statement;

    @BeforeEach
    void createDatabase() throws Exception {
        database = Database.create(directory.resolve(Database.FILE_NAME), TestData.databaseKey());
        statement = database.connection().createStatement();
        run("INSERT INTO usuario (id, nombre, cedula_profesional)"
                + " VALUES (1, 'Médica Prueba', 'CEDULA-PRUEBA-000')");
        run("INSERT INTO pacientes (id, nombre, apellido_paterno, sexo, fecha_nacimiento,"
                + " grupo_sanguineo, telefono, estado) VALUES (1, 'Paciente', 'Prueba 01', 'F',"
                + " '1973-01-01', 'desconocido', '555-000-0001', 'activo')");
        run("INSERT INTO pacientes (id, nombre, telefono)"
                + " VALUES (2, 'Paciente Prueba 02', '555-000-0002')");
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        statement.close();
        database.close();
    }

    final int run(String sql) throws SQLException {
        return statement.executeUpdate(sql);
    }

    final List<String> rows(String sql) throws SQLException {
        return TestData.rows(database.connection(), sql);
    }

    /** The statement fails, with a message that contains {@code reason}. */
    final void rejects(String sql, String reason) {
        SQLException error = assertThrows(SQLException.class, () -> run(sql), sql);
        assertTrue(error.getMessage().contains(reason), sql + " -> " + error.getMessage());
    }

    final void unchanged(String table, List<String> before) throws SQLException {
        assertEquals(before, rows("SELECT * FROM " + table + " ORDER BY 1"), table);
    }

    /**
     * No column can change along with the change that is admitted, so that a column added later
     * cannot be left out of the trigger.
     */
    final void admitsOnly(String table, String where, String admitted, String reason,
            List<String> admittedColumns) throws SQLException {
        for (String column : rows("SELECT name FROM pragma_table_info('" + table + "')")) {
            String name = column.substring(0, column.length() - 1);
            if (admittedColumns.contains(name)) {
                continue;
            }
            String other = "CASE WHEN " + name + " IS NULL THEN 1 WHEN typeof(" + name
                    + ") = 'integer' THEN " + name + " + 100 ELSE " + name + " || 'x' END";
            String prefix = admitted.isEmpty() ? "" : admitted + ", ";
            rejects("UPDATE " + table + " SET " + prefix + name + " = " + other + " WHERE "
                    + where, reason);
        }
    }

    final void recursiveTriggers(boolean on) throws SQLException {
        statement.execute("PRAGMA recursive_triggers = " + (on ? "ON" : "OFF"));
    }
}
