package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P1-08: RQ-15, RQ-15b, RQ-16, RQ-17, RQ-18, RQ-19, RQ-28 and the links of documents. */
class HistoryRulesTest extends SchemaTestBase {

    private static final String WITHDRAW =
            "retirado_en = datetime('now'), motivo_retiro = 'Motivo de prueba'";
    private static final List<String> WITHDRAWAL = List.of("retirado_en", "motivo_retiro");

    /** Withdrawal only, once; no delete or replacement; a new row keeps the former one. */
    private void appendOnly(String table, String columns, String values, String onlyOnce)
            throws SQLException {
        String insert = "INSERT INTO " + table + " (id, paciente_id, " + columns + ") VALUES ";
        run(insert + "(1, 1, " + values + ")");
        List<String> before = rows("SELECT * FROM " + table + " ORDER BY 1");
        // Alone, the withdrawal columns are stopped by the CHECK that wants both.
        admitsOnly(table, "id = 1", "", onlyOnce, WITHDRAWAL);
        admitsOnly(table, "id = 1", WITHDRAW, onlyOnce, WITHDRAWAL);
        rejects("UPDATE " + table + " SET retirado_en = datetime('now'), motivo_retiro = ''",
                "CHECK");
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM " + table, "no se puede borrar");
            rejects("REPLACE INTO " + table + " (id, paciente_id, " + columns + ") VALUES (1, 1, "
                    + values + ")", "ya existe");
        }
        unchanged(table, before);

        // A replacement: same patient, only one, and the former row stays.
        String replacing = "INSERT INTO " + table + " (paciente_id, " + columns
                + ", reemplaza_id) VALUES ";
        rejects(replacing + "(2, " + values + ", 1)", "no permitid");
        run(replacing + "(1, " + values + ", 1)");
        rejects(replacing + "(1, " + values + ", 1)", "ya existe");
        assertEquals(List.of("2|"), rows("SELECT count(*) FROM " + table));

        assertEquals(1, run("UPDATE " + table + " SET " + WITHDRAW + " WHERE id = 2"));
        rejects("UPDATE " + table + " SET " + WITHDRAW + " WHERE id = 2", onlyOnce);
        rejects("UPDATE " + table + " SET retirado_en = NULL, motivo_retiro = NULL WHERE id = 2",
                onlyOnce);
        rejects(replacing + "(1, " + values + ", 2)", "no permitid");
    }

    /** A withdrawal date is a datetime; only rows neither withdrawn nor replaced are in force. */
    private void inForceAndDates(String table, String columns, String values)
            throws SQLException {
        String insert = "INSERT INTO " + table + " (id, paciente_id, " + columns
                + ", reemplaza_id) VALUES ";
        run(insert + "(1, 1, " + values + ", NULL)");
        run(insert + "(2, 1, " + values + ", NULL)");
        run(insert + "(3, 1, " + values + ", 1)");
        String inForce = "SELECT id FROM " + table + "_vigentes ORDER BY id";
        assertEquals(List.of("2|", "3|"), rows(inForce));
        for (String wrong : List.of("ayer", "2026-03-11", "2026-02-30 10:00:00")) {
            rejects("UPDATE " + table + " SET retirado_en = '" + wrong
                    + "', motivo_retiro = 'x' WHERE id = 2", "CHECK");
        }
        run("UPDATE " + table + " SET " + WITHDRAW + " WHERE id = 2");
        assertEquals(List.of("3|"), rows(inForce));
        // Withdrawing a replacement does not bring back what it replaced.
        run("UPDATE " + table + " SET " + WITHDRAW + " WHERE id = 3");
        assertEquals(List.of(), rows(inForce));
    }

    @Test
    void p108HistoryInForce() throws Exception {
        inForceAndDates("antecedentes", "categoria, tipo, descripcion",
                "'patologico', 'cronica', 'x'");
    }

    @Test
    void p108AllergiesInForce() throws Exception {
        inForceAndDates("alergias", "sustancia", "'x'");
    }

    @Test
    void p108ScreeningsInForce() throws Exception {
        inForceAndDates("tamizajes", "tipo, fecha, resultado", "'pap', '2026-01-10', 'x'");
    }

    @Test
    void p108DocumentWithdrawalDateIsADatetime() throws Exception {
        run("INSERT INTO documentos (paciente_id, nombre_archivo, ruta_archivo)"
                + " VALUES (1, 'a.pdf', 'documents/a.pdf')");
        for (String wrong : List.of("ayer", "2026-03-11")) {
            rejects("UPDATE documentos SET retirado_en = '" + wrong + "', motivo_retiro = 'x'",
                    "CHECK");
        }
    }

    @Test
    void p108History() throws Exception {
        appendOnly("antecedentes", "categoria, tipo, descripcion",
                "'patologico', 'cronica', 'Antecedente de prueba'", "solo se puede retirar");
    }

    @Test
    void p108Allergies() throws Exception {
        appendOnly("alergias", "sustancia, severidad", "'Sustancia de prueba', 'leve'",
                "solo se puede retirar");
    }

    @Test
    void p108Screenings() throws Exception {
        appendOnly("tamizajes", "tipo, fecha, resultado",
                "'pap', '2026-01-10', 'Resultado de prueba'", "solo se puede retirar");
    }

    @Test
    void p108HistoryCategoriesAndTypes() throws Exception {
        String insert = "INSERT INTO antecedentes (paciente_id, categoria, tipo, parentesco,"
                + " descripcion) VALUES (1, ";
        run(insert + "'heredofamiliar', NULL, 'madre', 'x')");
        run(insert + "'no_patologico', 'religion', NULL, 'x')");
        run(insert + "'patologico', 'otro', NULL, 'x')");
        for (String wrong : List.of("'heredofamiliar', NULL, NULL, 'x')",
                "'heredofamiliar', 'otro', 'madre', 'x')", "'patologico', 'tabaco', NULL, 'x')",
                "'patologico', NULL, NULL, 'x')", "'no_patologico', 'cronica', NULL, 'x')",
                "'no_patologico', 'tabaco', 'madre', 'x')", "'patologico', 'otro', NULL, ' ')")) {
            rejects(insert + wrong, "CHECK");
        }
    }

    @Test
    void p108GynaecologicalSnapshotsNeverChange() throws Exception {
        // No field is mandatory (RQ-17).
        run("INSERT INTO gineco_obstetricos (id, paciente_id) VALUES (1, 1)");
        run("INSERT INTO gineco_obstetricos (id, paciente_id, gestas) VALUES (2, 1, 1)");
        List<String> before = rows("SELECT * FROM gineco_obstetricos ORDER BY 1");
        admitsOnly("gineco_obstetricos", "id = 1", "", "no se modifican", List.of());
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM gineco_obstetricos", "no se borran");
            rejects("REPLACE INTO gineco_obstetricos (id, paciente_id) VALUES (1, 1)",
                    "ya existe");
        }
        unchanged("gineco_obstetricos", before);
    }

    @Test
    void p108DocumentsAreOnlyWithdrawnAndLinkedToDrafts() throws Exception {
        run("INSERT INTO notas (id, paciente_id, tipo, motivo) VALUES (1, 1, 'primera', 'x')");
        String insert = "INSERT INTO documentos (paciente_id, nombre_archivo, ruta_archivo,"
                + " nota_id, aclaratoria_id) VALUES ";
        rejects(insert + "(2, 'a.pdf', 'documents/a.pdf', 1, NULL)", "Solo se liga");
        run(insert + "(1, 'a.pdf', 'documents/a.pdf', 1, NULL)");
        run("UPDATE notas SET " + CLOSE);
        rejects(insert + "(1, 'b.pdf', 'documents/b.pdf', 1, NULL)", "Solo se liga");
        run("INSERT INTO notas_aclaratorias (id, nota_id, contenido) VALUES (1, 1, 'x')");
        rejects(insert + "(2, 'b.pdf', 'documents/b.pdf', NULL, 1)", "Solo se liga");
        rejects(insert + "(1, 'b.pdf', 'documents/b.pdf', 1, 1)", "Solo se liga");
        run(insert + "(1, 'b.pdf', 'documents/b.pdf', NULL, 1)");
        run("UPDATE notas_aclaratorias SET " + CLOSE);
        rejects(insert + "(1, 'c.pdf', 'documents/c.pdf', NULL, 1)", "Solo se liga");
        run(insert + "(1, 'c.pdf', 'documents/c.pdf', NULL, NULL)");

        List<String> before = rows("SELECT * FROM documentos ORDER BY 1");
        for (int id = 1; id <= 3; id++) {
            admitsOnly("documentos", "id = " + id, "", "solo se puede retirar", WITHDRAWAL);
            admitsOnly("documentos", "id = " + id, WITHDRAW, "solo se puede retirar",
                    WITHDRAWAL);
        }
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM documentos", "no se puede borrar");
            rejects("REPLACE INTO documentos (id, paciente_id, nombre_archivo, ruta_archivo)"
                    + " VALUES (1, 1, 'x', 'x')", "ya existe");
        }
        unchanged("documentos", before);
        assertEquals(3, run("UPDATE documentos SET " + WITHDRAW));
    }

    /** D-026: allowed on purpose. The row stays, with its link and the reason. */
    @Test
    void p108ADocumentOfAClosedNoteCanBeWithdrawnWithAReason() throws Exception {
        run("INSERT INTO notas (id, paciente_id, tipo, motivo) VALUES (1, 1, 'primera', 'x')");
        run("INSERT INTO documentos (id, paciente_id, nota_id, nombre_archivo, ruta_archivo)"
                + " VALUES (1, 1, 1, 'a.pdf', 'documents/a.pdf')");
        run("UPDATE notas SET " + CLOSE);
        rejects("UPDATE documentos SET retirado_en = datetime('now')", "CHECK");

        assertEquals(1, run("UPDATE documentos SET " + WITHDRAW));

        assertEquals(List.of("1|a.pdf|Motivo de prueba|"),
                rows("SELECT nota_id, nombre_archivo, motivo_retiro FROM documentos"));
    }
}
