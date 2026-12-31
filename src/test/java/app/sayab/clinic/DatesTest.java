package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import app.sayab.TestData;
import app.sayab.db.Database;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P3-15: record dates are instants, so no screen can show the UTC day by mistake (D-030). */
class DatesTest {

    @TempDir
    Path directory;

    @Test
    void p315ANoteWrittenLateAtNightKeepsItsDay() throws Exception {
        ZoneId zone = ZoneId.of("America/Mexico_City");
        // 22:17 of 25 December in Mexico is already the 26 in UTC.
        Instant now = Instant.parse("2026-12-26T04:17:00Z");
        LocalDate day = LocalDate.of(2026, 12, 25);
        try (Database database = Database.create(
                directory.resolve(Database.FILE_NAME), TestData.databaseKey())) {
            Clinic clinic = new Clinic(database, Clock.fixed(now, zone));
            clinic.profile().createDoctor(
                    new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"));
            long patient = clinic.patients().createIncomplete("Paciente", "555").id();

            Notes.Note note = clinic.notes().find(clinic.notes().start(patient));

            assertEquals(now, note.createdAt());
            assertEquals(day, note.createdAt().atZone(zone).toLocalDate());
        }
    }
}
