package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.sayab.TestData;
import app.sayab.db.Database;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each test starts with an empty encrypted database and the doctor's profile. It is Wednesday
 * 2026-03-11, 10:00 local time (UTC-6), so 16:00 UTC.
 */
abstract class ClinicTestBase {

    static final LocalDate TODAY = LocalDate.of(2026, 3, 11);
    static final LocalDateTime STAMP = LocalDateTime.of(2026, 3, 11, 16, 0);
    static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-03-11T16:00:00Z"), ZoneOffset.ofHours(-6));

    @TempDir
    Path directory;

    Database database;
    Clinic clinic;

    @BeforeEach
    void openClinic() throws Exception {
        database = Database.create(directory.resolve(Database.FILE_NAME), TestData.password());
        clinic = new Clinic(database, CLOCK);
        clinic.profile().createDoctor(
                new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"));
    }

    @AfterEach
    void closeDatabase() throws SQLException {
        database.close();
    }

    static LocalDateTime at(int hour, int minute) {
        return TODAY.atTime(hour, minute);
    }

    static Patients.Data data(String name, String surname, String phone) {
        return new Patients.Data(name, surname, null, Patients.Sex.F,
                LocalDate.of(1973, 1, 1), Patients.BloodGroup.UNKNOWN, phone, null, null, null);
    }

    /** An active patient. */
    final long patient() {
        return clinic.patients().create(data("Paciente", "Prueba", "555-000-0001")).id();
    }

    final void sql(String statement) throws SQLException {
        try (Statement s = database.connection().createStatement()) {
            s.execute(statement);
        }
    }

    final List<String> rows(String query) throws SQLException {
        return TestData.rows(database.connection(), query);
    }

    /** "action|entity|id|field|" of every row of the audit log. */
    final List<String> audit() throws SQLException {
        return rows("SELECT accion, entidad, entidad_id, coalesce(campo, '-')"
                + " FROM registro_actividad ORDER BY id");
    }

    /** Everything stored, to show that an operation changed nothing. */
    final List<String> everything() throws SQLException {
        List<String> all = new ArrayList<>();
        for (String table : rows("SELECT name FROM sqlite_schema WHERE type = 'table'"
                + " ORDER BY name")) {
            String name = table.substring(0, table.length() - 1);
            all.add(name);
            all.addAll(rows("SELECT * FROM " + name + " ORDER BY 1"));
        }
        return all;
    }

    /** The operation fails with that error and changes nothing. */
    final <T extends ClinicException> T refused(Class<T> type, Runnable operation)
            throws SQLException {
        List<String> before = everything();
        T error = assertThrows(type, operation::run);
        assertEquals(before, everything());
        return error;
    }
}
