package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P1-03: RQ-20, RQ-22, RQ-23, RQ-25. Appointment 1 is from 10:00 to 10:50. */
class AppointmentRulesTest extends SchemaTestBase {

    private static final String OVERLAP = "se encima";

    @BeforeEach
    void createAppointment() throws SQLException {
        run(at("2026-03-11 10:00"));
    }

    private static String at(String start) {
        return "INSERT INTO citas (paciente_id, inicio, duracion_min) VALUES (1, '" + start
                + "', 50)";
    }

    @Test
    void p103WholeIntervalsNeverOverlap() throws Exception {
        assertEquals(List.of("2026-03-11 10:50|"), rows("SELECT fin FROM citas WHERE id = 1"));
        for (String start : List.of("2026-03-11 10:00", "2026-03-11 10:30",
                "2026-03-11 10:49", "2026-03-11 09:11", "2026-03-11 09:30")) {
            rejects(at(start), OVERLAP);
        }
        // Touching is allowed on both sides.
        run(at("2026-03-11 10:50"));
        run(at("2026-03-11 09:10"));
        // Across midnight.
        run(at("2026-03-11 23:30"));
        rejects(at("2026-03-12 00:10"), OVERLAP);
        run(at("2026-03-12 00:20"));
    }

    @Test
    void p103ReschedulingChecksTheIntervalAndKeepsHistory() throws Exception {
        run(at("2026-03-11 12:00"));
        rejects("UPDATE citas SET inicio = '2026-03-11 10:30' WHERE id = 2", OVERLAP);
        rejects("UPDATE OR IGNORE citas SET inicio = '2026-03-11 10:30' WHERE id = 2", OVERLAP);
        // Overlapping its own former time is fine.
        run("UPDATE citas SET inicio = '2026-03-11 10:10' WHERE id = 1");
        assertEquals(List.of("1|2026-03-11 10:00|2026-03-11 10:10|"), rows(
                "SELECT cita_id, inicio_anterior, inicio_nuevo FROM citas_reprogramaciones"));
        rejects("UPDATE citas_reprogramaciones SET inicio_nuevo = 'x'", "no se modifica");
        rejects("DELETE FROM citas_reprogramaciones", "no se borra");
        rejects("REPLACE INTO citas_reprogramaciones (id, cita_id, inicio_anterior,"
                + " inicio_nuevo) VALUES (1, 1, 'x', 'y')", "ya existe");
    }

    @Test
    void p103CancelledAppointmentsDoNotBlock() throws Exception {
        run("UPDATE citas SET estado = 'cancelada' WHERE id = 1");
        run(at("2026-03-11 10:00"));
        // The other states do occupy their time.
        run("UPDATE citas SET estado = 'no_se_presento' WHERE id = 2");
        rejects(at("2026-03-11 10:00"), OVERLAP);
    }

    @Test
    void p103OnlyAPendingAppointmentChanges() throws Exception {
        int hour = 12;
        for (String state : List.of("realizada", "no_se_presento", "cancelada")) {
            run(at("2026-03-11 " + hour + ":00"));
            String where = " WHERE inicio = '2026-03-11 " + hour++ + ":00'";
            run("UPDATE citas SET estado = '" + state + "'" + where);
            for (String change : List.of("estado = 'pendiente'", "estado = 'realizada'",
                    "estado = 'cancelada'", "inicio = '2026-04-01 10:00'")) {
                rejects("UPDATE citas SET " + change + where, "no permitido");
            }
        }
        rejects("UPDATE citas SET inicio = '2026-04-01 10:00', estado = 'realizada'"
                + " WHERE id = 1", "no permitido");
        rejects("UPDATE citas SET paciente_id = 2 WHERE id = 1", "no permitido");
        rejects("UPDATE citas SET duracion_min = 10 WHERE id = 1", "no permitido");
        rejects("INSERT INTO citas (paciente_id, inicio, duracion_min, estado)"
                + " VALUES (1, '2026-05-01 10:00', 50, 'realizada')", "no permitida");
    }

    @Test
    void p103DurationIsTheConfiguredOne() throws Exception {
        rejects("INSERT INTO citas (paciente_id, inicio, duracion_min)"
                + " VALUES (1, '2026-05-01 10:00', 30)", "no permitida");
        run("UPDATE configuracion SET duracion_cita_min = 30");
        run("INSERT INTO citas (paciente_id, inicio, duracion_min)"
                + " VALUES (1, '2026-05-01 10:00', 30)");
        assertEquals(List.of("50|", "30|"),
                rows("SELECT duracion_min FROM citas ORDER BY id"));
    }

    @Test
    void p103StartMustBeAValidLocalTime() {
        for (String start : List.of("2026-03-11 9:00", "2026-03-11T09:00", "2026-02-30 10:00",
                "2026-03-11 24:00", "2026-03-11 09:00:00", "mañana")) {
            rejects(at(start), "CHECK");
        }
    }

    @Test
    void p103NoAppointmentIsDeletedOrReplaced() throws Exception {
        List<String> before = rows("SELECT * FROM citas ORDER BY 1");
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM citas", "no se puede borrar");
            rejects("REPLACE INTO citas (id, paciente_id, inicio, duracion_min)"
                    + " VALUES (1, 1, '2026-06-01 10:00', 50)", "ya existe");
        }
        unchanged("citas", before);
    }
}
