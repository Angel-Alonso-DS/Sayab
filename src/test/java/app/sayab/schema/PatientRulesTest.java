package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** P1-02: RQ-01, RQ-02, RQ-05. */
class PatientRulesTest extends SchemaTestBase {

    @Test
    void p102IncompletePatientNeedsOnlyNameAndPhone() throws Exception {
        assertEquals(List.of("incompleto|"), rows("SELECT estado FROM pacientes WHERE id = 2"));
        rejects("INSERT INTO pacientes (nombre) VALUES ('Paciente Prueba')", "NOT NULL");
        rejects("INSERT INTO pacientes (telefono) VALUES ('555-000-0003')", "NOT NULL");
        rejects("INSERT INTO pacientes (nombre, telefono) VALUES ('  ', '555-000-0003')",
                "CHECK");
        rejects("INSERT INTO pacientes (nombre, telefono) VALUES ('Paciente Prueba', '')",
                "CHECK");
    }

    @Test
    void p102ActivationRequiresAllMandatoryData() throws Exception {
        String activate = "UPDATE pacientes SET estado = 'activo' WHERE id = 2";
        rejects(activate, "CHECK");
        run("UPDATE pacientes SET apellido_materno = 'Prueba' WHERE id = 2");
        rejects(activate, "CHECK");
        run("UPDATE pacientes SET sexo = 'M' WHERE id = 2");
        rejects(activate, "CHECK");
        run("UPDATE pacientes SET fecha_nacimiento = '1980-05-05' WHERE id = 2");
        rejects(activate, "CHECK");
        // "desconocido" counts as a captured blood group, and one surname is enough.
        run("UPDATE pacientes SET grupo_sanguineo = 'desconocido' WHERE id = 2");
        assertEquals(1, run(activate));
        rejects("UPDATE pacientes SET sexo = NULL WHERE id = 2", "CHECK");
        rejects("UPDATE pacientes SET estado = 'incompleto' WHERE id = 2", "no permitido");
    }

    @Test
    void p102InvalidValuesAreRejected() {
        rejects("UPDATE pacientes SET grupo_sanguineo = 'C+' WHERE id = 1", "CHECK");
        rejects("UPDATE pacientes SET sexo = 'X' WHERE id = 1", "CHECK");
        rejects("UPDATE pacientes SET fecha_nacimiento = '2026-02-30' WHERE id = 1", "CHECK");
        rejects("UPDATE pacientes SET fecha_nacimiento = 'ayer' WHERE id = 1", "CHECK");
    }

    @Test
    void p102ArchivingReturnsToThePreviousState() throws Exception {
        for (String id : List.of("1", "2")) {
            String previous = rows("SELECT estado FROM pacientes WHERE id = " + id).getFirst()
                    .replace("|", "");
            String where = " WHERE id = " + id;
            rejects("UPDATE pacientes SET estado = 'archivado'" + where, "no permitido");
            run("UPDATE pacientes SET estado = 'archivado', estado_previo = estado" + where);
            rejects("UPDATE pacientes SET estado_previo = CASE estado_previo WHEN 'activo'"
                    + " THEN 'incompleto' ELSE 'activo' END" + where, "no permitido");
            String other = previous.equals("activo") ? "incompleto" : "activo";
            rejects("UPDATE pacientes SET estado = '" + other + "', estado_previo = NULL" + where,
                    "no permitido");
            run("UPDATE pacientes SET estado = estado_previo, estado_previo = NULL" + where);
            assertEquals(List.of(previous + "|"),
                    rows("SELECT estado FROM pacientes" + where));
        }
        rejects("INSERT INTO pacientes (nombre, telefono, estado, estado_previo)"
                + " VALUES ('P', '5', 'archivado', 'incompleto')", "archivado");
    }

    @Test
    void p102NoPatientIsDeletedOrReplaced() throws Exception {
        List<String> before = rows("SELECT * FROM pacientes ORDER BY 1");
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("DELETE FROM pacientes WHERE id = 2", "no se puede borrar");
            rejects("REPLACE INTO pacientes (id, nombre, telefono) VALUES (2, 'x', '5')",
                    "ya existe");
            run("UPDATE pacientes SET curp = 'CURP-PRUEBA-1' WHERE id = 1");
            rejects("INSERT OR REPLACE INTO pacientes (nombre, telefono, curp)"
                    + " VALUES ('x', '5', 'CURP-PRUEBA-1')", "ya existe");
            rejects("UPDATE OR REPLACE pacientes SET curp = 'CURP-PRUEBA-1' WHERE id = 2",
                    "ya existe");
            rejects("UPDATE OR REPLACE pacientes SET id = 1 WHERE id = 2", "ya existe");
            run("UPDATE pacientes SET curp = NULL WHERE id = 1");
        }
        unchanged("pacientes", before);
    }
}
