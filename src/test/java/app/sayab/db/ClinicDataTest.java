package app.sayab.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import app.sayab.TestData;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClinicDataTest {

    @TempDir
    Path directory;

    @Test
    void loadsWhatTheScreensShow() throws Exception {
        try (Database database = TestData.seeded(directory)) {
            ClinicData data = ClinicData.load(database);

            assertEquals("Médica Prueba", data.doctorName());
            assertEquals(10, data.patients().size());
            assertEquals("Paciente Prueba 01", data.patients().getFirst().fullName());
            assertEquals(15, data.appointments().size());
            // Newest first.
            assertEquals("abierta", data.consultations().getFirst().status());
            assertEquals("cerrada", data.consultations().getLast().status());
            assertEquals(SampleData.DOCUMENT_PATH, data.documents().getFirst().path());
        }
    }
}
