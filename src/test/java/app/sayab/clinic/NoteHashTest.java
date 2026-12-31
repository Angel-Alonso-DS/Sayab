package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.db.Database;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P2-05: the closing hash (RQ-10). Note 1 and addendum 1 are closed. */
class NoteHashTest extends ClinicTestBase {

    // Computed from the documented format with a separate program, not with NoteHash.
    private static final String NOTE =
            "v1:54e516eca44732fe08b03f3f12a417a4c5e2d383dda2dd9807057a64830566c5";
    private static final String ADDENDUM =
            "v1:96475631c54c2075f1478185516e1f45cc32fadb86d991b7615c0fdd8905115c";

    @BeforeEach
    void closeNoteAndAddendum() throws SQLException {
        long appointment = clinic.appointments().schedule(patient(), at(9, 0));
        long note = clinic.notes().startFromAppointment(appointment);
        clinic.notes().saveDraft(note, new Notes.Content("Motivo ficticio ñ",
                "Padecimiento ficticio", null, null, null, null, "Diagnóstico ficticio", null,
                null, null));
        clinic.notes().saveVitals(note,
                new Notes.Vitals("120/80", 70, null, 36.5, 98, 70.0, 170.0));
        // Attaching documents is another milestone. Inserted out of order on purpose.
        sql("INSERT INTO documentos (id, paciente_id, nota_id, nombre_archivo, ruta_archivo)"
                + " VALUES (7, 1, 1, 'b.pdf', 'documents/b.pdf')");
        sql("INSERT INTO documentos (id, paciente_id, nota_id, nombre_archivo, ruta_archivo,"
                + " hash_integridad) VALUES (3, 1, 1, 'a.pdf', 'documents/a.pdf', 'hash-a')");
        clinic.notes().close(note);
        long addendum = clinic.notes().createAddendum(note);
        clinic.notes().saveAddendum(addendum, "Aclaración ficticia");
        clinic.notes().closeAddendum(addendum);
    }

    @Test
    void p205FixedVectorFreezesTheFormat() {
        assertEquals(NOTE, clinic.notes().find(1).hash());
        assertEquals(ADDENDUM, clinic.notes().findAddendum(1).hash());
    }

    @Test
    void p205ReopeningTheDatabaseDoesNotChangeTheResult() throws Exception {
        database.close();
        database = Database.open(directory.resolve(Database.FILE_NAME), TestData.databaseKey());
        clinic = new Clinic(database, CLOCK);

        assertTrue(clinic.notes().verify(1));
        assertTrue(clinic.notes().verifyAddendum(1));
    }

    @Test
    void p205WithdrawingALinkedDocumentKeepsTheNoteValid() throws Exception {
        sql("UPDATE documentos SET retirado_en = '2026-03-12 10:00:00', motivo_retiro = 'x'");
        assertTrue(clinic.notes().verify(1));
    }

    /** What the schema forbids, done as someone with the password and another tool could. */
    private void allowTampering() throws SQLException {
        for (String trigger : rows("SELECT name FROM sqlite_schema WHERE type = 'trigger'")) {
            sql("DROP TRIGGER " + trigger.substring(0, trigger.length() - 1));
        }
        sql("PRAGMA foreign_keys = OFF");
        sql("PRAGMA ignore_check_constraints = ON");
    }

    private void altered(String table, String column, String where, boolean expected)
            throws SQLException {
        sql("CREATE TEMP TABLE original AS SELECT rowid AS fila, " + column
                + " AS valor FROM " + table + " WHERE " + where);
        sql("UPDATE " + table + " SET " + column + " = CASE WHEN " + column + " IS NULL THEN 1"
                + " WHEN typeof(" + column + ") = 'text' THEN " + column + " || 'x' ELSE "
                + column + " + 1 END WHERE " + where);
        assertEquals(expected, clinic.notes().verify(1), table + "." + column);
        sql("UPDATE " + table + " SET " + column + " = (SELECT valor FROM original) WHERE"
                + " rowid = (SELECT fila FROM original)");
        sql("DROP TABLE original");
        assertTrue(clinic.notes().verify(1), "restored " + table + "." + column);
    }

    @Test
    void p205AlteringAnyCoveredValueFailsTheVerification() throws Exception {
        allowTampering();
        for (String column : List.of("paciente_id", "cita_id", "tipo", "creado_en", "motivo",
                "padecimiento_actual", "interrogatorio_aparatos", "evolucion",
                "exploracion_fisica", "resultados_estudios", "diagnostico", "tratamiento",
                "plan", "pronostico", "cerrada_en", "firmada_por", "firmante_nombre",
                "firmante_cedula", "hash_contenido")) {
            altered("notas", column, "id = 1", false);
        }
        for (String column : List.of("presion_arterial", "frecuencia_cardiaca",
                "frecuencia_respiratoria", "temperatura_c", "saturacion_oxigeno", "peso_kg",
                "talla_cm")) {
            altered("signos_vitales", column, "nota_id = 1", false);
        }
        altered("documentos", "hash_integridad", "id = 3", false);
        altered("documentos", "hash_integridad", "id = 7", false);
        // Not part of what was signed.
        altered("documentos", "nombre_archivo", "id = 3", true);

        sql("UPDATE notas SET id = 99 WHERE id = 1");
        sql("UPDATE signos_vitales SET nota_id = 99");
        sql("UPDATE documentos SET nota_id = 99");
        assertFalse(clinic.notes().verify(99), "id");
    }

    @Test
    void p205AddingOrRemovingALinkedDocumentFailsTheVerification() throws Exception {
        allowTampering();
        sql("UPDATE documentos SET nota_id = NULL WHERE id = 7");
        assertFalse(clinic.notes().verify(1));
        sql("UPDATE documentos SET nota_id = 1 WHERE id = 7");
        sql("INSERT INTO documentos (id, paciente_id, nota_id, nombre_archivo, ruta_archivo)"
                + " VALUES (9, 1, 1, 'c.pdf', 'documents/c.pdf')");
        assertFalse(clinic.notes().verify(1));
    }

    @Test
    void p205AlteringAnAddendumFailsItsVerification() throws Exception {
        allowTampering();
        for (String column : List.of("nota_id", "creado_en", "contenido", "cerrada_en",
                "firmada_por", "firmante_nombre", "firmante_cedula")) {
            sql("SAVEPOINT alteracion");
            sql("UPDATE notas_aclaratorias SET " + column + " = " + column + " || '1'");
            assertFalse(clinic.notes().verifyAddendum(1), column);
            sql("ROLLBACK TO alteracion");
            sql("RELEASE alteracion");
        }
        assertTrue(clinic.notes().verifyAddendum(1));
    }
}
