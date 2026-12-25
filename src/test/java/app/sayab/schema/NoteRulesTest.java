package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P1-04 to P1-07: RQ-09, RQ-10, RQ-12, RQ-13, RQ-14, RQ-24, RQ-43. Note 1 is a draft. */
class NoteRulesTest extends SchemaTestBase {

    private static final String ANNUL =
            "anulada_en = '2026-03-12 10:00:00', motivo_anulacion = 'Motivo de prueba'";
    private static final List<String> ANNULMENT = List.of("anulada_en", "motivo_anulacion");

    @BeforeEach
    void createDraft() throws SQLException {
        run("INSERT INTO citas (id, paciente_id, inicio, duracion_min)"
                + " VALUES (1, 1, '2026-03-11 10:00', 50)");
        run("INSERT INTO notas (id, paciente_id, tipo, cita_id, diagnostico)"
                + " VALUES (1, 1, 'primera', 1, 'DIAGNOSTICO-DE-PRUEBA')");
        run("INSERT INTO signos_vitales (nota_id, peso_kg, talla_cm) VALUES (1, 70, 170)");
    }

    private void close(int note) throws SQLException {
        run("UPDATE notas SET " + CLOSE + " WHERE id = " + note);
    }

    @Test
    void p104DraftAcceptsUpdatesAndIsDiscardedNotDeleted() throws Exception {
        run("UPDATE notas SET motivo = 'x', diagnostico = 'y' WHERE id = 1");
        rejects("DELETE FROM notas WHERE id = 1", "no se puede borrar");
        run("UPDATE notas SET estado = 'descartada', descartada_en = datetime('now')");
        assertEquals(List.of("y|descartada|"),
                rows("SELECT diagnostico, estado FROM notas"));
        for (String change : List.of("motivo = 'z'", CLOSE,
                "estado = 'borrador', descartada_en = NULL", ANNUL)) {
            rejects("UPDATE notas SET " + change, "descartada");
        }
        rejects("DELETE FROM notas", "no se puede borrar");
        rejects("REPLACE INTO notas (id, paciente_id, tipo) VALUES (1, 1, 'primera')",
                "ya existe");
    }

    @Test
    void p104ClosedNoteAdmitsOnlyItsAnnulment() throws Exception {
        close(1);
        List<String> before = rows("SELECT * FROM notas ORDER BY 1");
        // Alone, the annulment columns are stopped by the CHECK that wants both.
        admitsOnly("notas", "id = 1", "", "solo se puede anular", ANNULMENT);
        admitsOnly("notas", "id = 1", ANNUL, "solo se puede anular", ANNULMENT);
        rejects("UPDATE notas SET anulada_en = '2026-03-12', motivo_anulacion = '  '", "CHECK");
        rejects("UPDATE notas SET anulada_en = '2026-03-12'", "CHECK");
        rejects("UPDATE notas SET motivo_anulacion = 'x'", "solo se puede anular");
        unchanged("notas", before);

        assertEquals(1, run("UPDATE notas SET " + ANNUL));
        for (String change : List.of(ANNUL, "anulada_en = NULL, motivo_anulacion = NULL",
                "motivo_anulacion = 'otro'")) {
            rejects("UPDATE notas SET " + change, "solo se puede anular");
        }
    }

    @Test
    void p104ClosedNoteResistsDeleteReplaceAndUpsert() throws Exception {
        close(1);
        run("INSERT INTO notas (id, paciente_id, tipo) VALUES (2, 1, 'subsecuente')");
        List<String> before = rows("SELECT * FROM notas ORDER BY 1");
        String values = " (id, paciente_id, tipo, diagnostico) VALUES (1, 1, 'primera', 'x')";
        // Also without the pragma: the schema does not depend on it.
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM notas WHERE id = 1", "no se puede borrar");
            rejects("INSERT OR REPLACE INTO notas" + values, "ya existe");
            rejects("REPLACE INTO notas" + values, "ya existe");
            rejects("INSERT INTO notas" + values
                    + " ON CONFLICT(id) DO UPDATE SET diagnostico = 'x'", "ya existe");
            rejects("UPDATE OR REPLACE notas SET id = 1 WHERE id = 2", "no permitido");
            // Conflicts through the other unique keys would replace it too.
            rejects("INSERT OR REPLACE INTO notas (paciente_id, tipo) VALUES (1, 'primera')",
                    "ya existe");
            rejects("INSERT OR REPLACE INTO notas (paciente_id, tipo, cita_id)"
                    + " VALUES (1, 'subsecuente', 1)", "ya existe");
            rejects("UPDATE OR REPLACE notas SET cita_id = 1 WHERE id = 2", "ya tiene");
            unchanged("notas", before);
        }
    }

    @Test
    void p105ClosingRequiresSignatureDateAndHash() throws Exception {
        for (String missing : List.of("cerrada_en", "hash_contenido")) {
            rejects("UPDATE notas SET " + CLOSE.replaceFirst(missing + " = '[^']*'",
                    missing + " = ''"), "CHECK");
        }
        rejects("UPDATE notas SET estado = 'cerrada'", "no coincide");
        rejects("UPDATE notas SET estado = 'cerrada', " + SIGNATURE, "CHECK");
        rejects("UPDATE notas SET " + CLOSE + ", firmante_nombre = 'Otra'", "no coincide");
        rejects("UPDATE notas SET " + CLOSE + ", " + ANNUL, "no permitido");
        rejects("INSERT INTO notas (paciente_id, tipo, estado) VALUES (1, 'subsecuente',"
                + " 'cerrada')", "como borrador");
        close(1);
        // Editing the profile does not change what was signed.
        run("UPDATE usuario SET nombre = 'Médica Prueba Dos'");
        assertEquals(List.of("Médica Prueba|CEDULA-PRUEBA-000|"),
                rows("SELECT firmante_nombre, firmante_cedula FROM notas"));
    }

    @Test
    void p105NoNoteOfAnIncompletePatientIsClosed() throws Exception {
        for (String type : List.of("primera", "subsecuente")) {
            run("INSERT INTO notas (paciente_id, tipo, motivo) VALUES (2, '" + type
                    + "', 'x')");
        }
        rejects("UPDATE notas SET " + CLOSE + " WHERE paciente_id = 2", "incompletos");
        // Nor while archived, if the data were incomplete before.
        run("UPDATE pacientes SET estado = 'archivado', estado_previo = estado WHERE id = 2");
        rejects("UPDATE notas SET " + CLOSE + " WHERE paciente_id = 2", "incompletos");
    }

    @Test
    void p105FirstNoteSectionsAndSingleFirstNoteInForce() throws Exception {
        for (String section : List.of("padecimiento_actual", "interrogatorio_aparatos")) {
            rejects("INSERT INTO notas (paciente_id, tipo, " + section
                    + ") VALUES (1, 'subsecuente', 'x')", "CHECK");
            run("UPDATE notas SET " + section + " = 'x' WHERE id = 1");
        }
        rejects("UPDATE notas SET tipo = 'subsecuente' WHERE id = 1", "no permitido");
        String first = "INSERT INTO notas (paciente_id, tipo) VALUES (1, 'primera')";
        rejects(first, "ya existe");
        // Neither a discarded nor an annulled first note counts.
        run("UPDATE notas SET estado = 'descartada', descartada_en = datetime('now')"
                + " WHERE id = 1");
        run(first);
        rejects(first, "ya existe");
        run("UPDATE notas SET motivo = 'x' WHERE id = 2");
        close(2);
        run("UPDATE notas SET " + ANNUL + " WHERE id = 2");
        run(first);
    }

    @Test
    void p105AppointmentOfTheNoteBelongsToThePatient() throws Exception {
        // Appointment 2 has no note yet.
        run("INSERT INTO citas (id, paciente_id, inicio, duracion_min)"
                + " VALUES (2, 1, '2026-03-11 12:00', 50)");
        rejects("INSERT INTO notas (paciente_id, tipo, cita_id)"
                + " VALUES (2, 'subsecuente', 2)", "no es del paciente");
        run("INSERT INTO notas (id, paciente_id, tipo) VALUES (2, 2, 'subsecuente')");
        rejects("UPDATE notas SET cita_id = 2 WHERE id = 2", "no es del paciente");
    }

    @Test
    void p105AnEmptyNoteIsNotClosed() throws Exception {
        run("INSERT INTO notas (id, paciente_id, tipo) VALUES (2, 1, 'subsecuente')");
        String close = "UPDATE notas SET " + CLOSE + " WHERE id = 2";
        rejects(close, "nota vacia");
        // Blank text and a row of vital signs without values are still empty.
        run("UPDATE notas SET motivo = '   ', plan = char(9, 10, 13, 160) WHERE id = 2");
        run("INSERT INTO signos_vitales (nota_id, presion_arterial) VALUES (2, '  ')");
        rejects(close, "nota vacia");
    }

    @Test
    void p105AnySingleSectionIsEnoughToClose() throws Exception {
        int note = 2;
        for (String section : List.of("motivo", "evolucion", "exploracion_fisica",
                "resultados_estudios", "diagnostico", "tratamiento", "plan", "pronostico")) {
            run("INSERT INTO notas (id, paciente_id, tipo, " + section + ") VALUES (" + note
                    + ", 1, 'subsecuente', 'x')");
            close(note++);
        }
        // Those of the first note: one first note in force at a time.
        run("UPDATE notas SET diagnostico = NULL, padecimiento_actual = 'x' WHERE id = 1");
        close(1);
        run("UPDATE notas SET " + ANNUL + " WHERE id = 1");
        run("INSERT INTO notas (id, paciente_id, tipo, interrogatorio_aparatos) VALUES (" + note
                + ", 1, 'primera', 'x')");
        close(note++);
        // Vital signs are a section too.
        for (String vital : List.of("presion_arterial", "frecuencia_cardiaca",
                "frecuencia_respiratoria", "temperatura_c", "saturacion_oxigeno", "peso_kg",
                "talla_cm")) {
            run("INSERT INTO notas (id, paciente_id, tipo) VALUES (" + note
                    + ", 1, 'subsecuente')");
            run("INSERT INTO signos_vitales (nota_id, " + vital + ") VALUES (" + note + ", 60)");
            close(note++);
        }
    }

    @Test
    void p107AnEmptyAddendumIsNotClosed() throws Exception {
        close(1);
        run("INSERT INTO notas_aclaratorias (id, nota_id) VALUES (1, 1)");
        String close = "UPDATE notas_aclaratorias SET " + CLOSE;
        rejects(close, "aclaratoria vacia");
        run("UPDATE notas_aclaratorias SET contenido = char(32, 9, 10)");
        rejects(close, "aclaratoria vacia");
        run("UPDATE notas_aclaratorias SET contenido = 'x'");
        run(close);
    }

    @Test
    void p105NotesAreLinkedOnlyToPendingOrDoneAppointments() throws Exception {
        int id = 2;
        for (String state : List.of("cancelada", "no_se_presento", "pendiente", "realizada")) {
            run("INSERT INTO citas (id, paciente_id, inicio, duracion_min) VALUES (" + id
                    + ", 1, '2026-04-0" + id + " 10:00', 50)");
            if (!state.equals("pendiente")) {
                run("UPDATE citas SET estado = '" + state + "' WHERE id = " + id);
            }
            String insert = "INSERT INTO notas (paciente_id, tipo, cita_id)"
                    + " VALUES (1, 'subsecuente', " + id + ")";
            if (state.equals("pendiente") || state.equals("realizada")) {
                run(insert);
            } else {
                rejects(insert, "no admite notas");
                run("INSERT INTO notas (id, paciente_id, tipo) VALUES (" + (10 + id)
                        + ", 1, 'subsecuente')");
                rejects("UPDATE notas SET cita_id = " + id + " WHERE id = " + (10 + id),
                        "no admite notas");
            }
            id++;
        }
    }

    @Test
    void p103AppointmentWithANoteInForceIsNotCancelledNorMissed() throws Exception {
        // Note 1, a draft, is linked to appointment 1; then it is closed.
        for (boolean closed : new boolean[] {false, true}) {
            if (closed) {
                close(1);
            }
            for (String state : List.of("cancelada", "no_se_presento")) {
                rejects("UPDATE citas SET estado = '" + state + "' WHERE id = 1",
                        "nota vigente");
            }
        }
        assertEquals(1, run("UPDATE citas SET estado = 'realizada' WHERE id = 1"));
    }

    @Test
    void p103DiscardedAndAnnulledNotesDoNotHoldTheAppointment() throws Exception {
        run("UPDATE notas SET estado = 'descartada', descartada_en = datetime('now')");
        assertEquals(1, run("UPDATE citas SET estado = 'cancelada' WHERE id = 1"));

        run("INSERT INTO citas (id, paciente_id, inicio, duracion_min)"
                + " VALUES (2, 1, '2026-03-12 10:00', 50)");
        run("INSERT INTO notas (id, paciente_id, tipo, cita_id, motivo)"
                + " VALUES (2, 1, 'subsecuente', 2, 'x')");
        close(2);
        run("UPDATE notas SET " + ANNUL + " WHERE id = 2");
        assertEquals(1, run("UPDATE citas SET estado = 'no_se_presento' WHERE id = 2"));
    }

    @Test
    void p104ClosingAnnullingAndDiscardingDatesAreDatetimes() throws Exception {
        for (String wrong : List.of("ayer", "2026-03-11", "2026-03-11 10:00",
                "2026-03-11T10:00:00", "2026-02-30 10:00:00", "2026-03-11 24:00:00")) {
            String value = "'" + wrong + "'";
            rejects("UPDATE notas SET " + CLOSE.replace("'2026-03-11 10:00:00'", value)
                    + " WHERE id = 1", "CHECK");
            rejects("UPDATE notas SET estado = 'descartada', descartada_en = " + value, "CHECK");
        }
        close(1);
        run("INSERT INTO notas_aclaratorias (id, nota_id, contenido) VALUES (1, 1, 'x')");
        for (String value : List.of("'ayer'", "'2026-03-11'")) {
            rejects("UPDATE notas_aclaratorias SET "
                    + CLOSE.replace("'2026-03-11 10:00:00'", value), "CHECK");
            rejects("UPDATE notas_aclaratorias SET estado = 'descartada', descartada_en = "
                    + value, "CHECK");
            rejects("UPDATE notas SET anulada_en = " + value + ", motivo_anulacion = 'x'"
                    + " WHERE id = 1", "CHECK");
        }
    }

    @Test
    void p106VitalSignsFollowTheirNote() throws Exception {
        run("UPDATE signos_vitales SET peso_kg = 71 WHERE nota_id = 1");
        rejects("DELETE FROM signos_vitales", "no se borran");
        rejects("UPDATE signos_vitales SET saturacion_oxigeno = 101", "CHECK");
        run("INSERT INTO notas (id, paciente_id, tipo, motivo) VALUES (2, 1, 'subsecuente', 'x')");
        run("INSERT INTO notas (id, paciente_id, tipo) VALUES (3, 1, 'subsecuente')");
        rejects("UPDATE signos_vitales SET nota_id = 2", "no admite cambios");
        close(1);
        close(2);
        run("UPDATE notas SET estado = 'descartada', descartada_en = datetime('now')"
                + " WHERE id = 3");
        List<String> before = rows("SELECT * FROM signos_vitales ORDER BY 1");
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("INSERT INTO signos_vitales (nota_id) VALUES (2)", "no admite cambios");
            rejects("INSERT INTO signos_vitales (nota_id) VALUES (3)", "no admite cambios");
            rejects("REPLACE INTO signos_vitales (nota_id, peso_kg) VALUES (1, 1)", "signos");
            rejects("UPDATE signos_vitales SET peso_kg = 1", "no admite cambios");
            rejects("DELETE FROM signos_vitales", "no se borran");
        }
        unchanged("signos_vitales", before);
    }

    @Test
    void p107AddendaOnlyOnClosedNotesThatAreNotAnnulled() throws Exception {
        String addendum = "INSERT INTO notas_aclaratorias (nota_id, contenido) VALUES (1, 'x')";
        rejects(addendum, "Solo se aclara");
        close(1);
        rejects("INSERT INTO notas_aclaratorias (nota_id, estado) VALUES (1, 'descartada')",
                "Solo se aclara");
        run(addendum);
        run("UPDATE notas SET " + ANNUL);
        rejects(addendum, "Solo se aclara");
        // A draft written before the annulment can only be discarded.
        rejects("UPDATE notas_aclaratorias SET " + CLOSE, "no permitido");
        rejects("UPDATE notas_aclaratorias SET contenido = 'y'", "no permitido");
        run("UPDATE notas_aclaratorias SET estado = 'descartada',"
                + " descartada_en = datetime('now')");
    }

    @Test
    void p107ClosedAndDiscardedAddendaNeverChange() throws Exception {
        close(1);
        run("INSERT INTO notas_aclaratorias (id, nota_id, contenido) VALUES (1, 1, 'x')");
        run("INSERT INTO notas_aclaratorias (id, nota_id, contenido) VALUES (2, 1, 'y')");
        rejects("UPDATE notas_aclaratorias SET estado = 'cerrada' WHERE id = 1", "no coincide");
        run("UPDATE notas_aclaratorias SET " + CLOSE + " WHERE id = 1");
        run("UPDATE notas_aclaratorias SET estado = 'descartada',"
                + " descartada_en = datetime('now') WHERE id = 2");
        List<String> before = rows("SELECT * FROM notas_aclaratorias ORDER BY 1");
        admitsOnly("notas_aclaratorias", "id = 1", "", "no permitido", List.of());
        admitsOnly("notas_aclaratorias", "id = 2", "", "no permitido", List.of());
        String values = " (id, nota_id, contenido) VALUES (1, 1, 'z')";
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM notas_aclaratorias", "no se puede borrar");
            rejects("INSERT OR REPLACE INTO notas_aclaratorias" + values, "ya existe");
            rejects("REPLACE INTO notas_aclaratorias" + values, "ya existe");
            rejects("INSERT INTO notas_aclaratorias" + values
                    + " ON CONFLICT(id) DO UPDATE SET contenido = 'z'", "ya existe");
            rejects("UPDATE OR REPLACE notas_aclaratorias SET id = 1 WHERE id = 2",
                    "no permitido");
        }
        unchanged("notas_aclaratorias", before);
        // A closed addendum is corrected with another one.
        run("INSERT INTO notas_aclaratorias (nota_id, contenido) VALUES (1, 'corrección')");
    }
}
