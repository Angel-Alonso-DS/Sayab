package app.sayab.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** P1-09: RQ-03, RQ-34, RNF-03. */
class AuditLogTest extends SchemaTestBase {

    @Test
    void p109OnlyListedActionsAndColumnNames() throws Exception {
        run("INSERT INTO registro_actividad (accion, entidad, entidad_id, campo)"
                + " VALUES ('editar_paciente', 'paciente', 1, 'telefono')");
        run("INSERT INTO registro_actividad (accion) VALUES ('acceso')");
        for (String wrong : List.of(
                "(accion) VALUES ('Diagnóstico de prueba')",
                "(accion, entidad) VALUES ('acceso', 'otra cosa')",
                "(accion, entidad_id) VALUES ('acceso', 'texto libre')",
                "(accion, entidad, campo) VALUES ('editar_paciente', 'paciente', '5550000001')",
                "(accion, entidad, campo) VALUES ('cerrar_nota', 'nota', 'telefono')")) {
            rejects("INSERT INTO registro_actividad " + wrong, "CHECK");
        }
    }

    @Test
    void p109NoFreeTextColumnAndNoChanges() throws Exception {
        assertEquals(List.of("id|", "usuario_id|", "accion|", "entidad|", "entidad_id|", "campo|",
                "fecha|"), rows("SELECT name FROM pragma_table_info('registro_actividad')"));
        run("INSERT INTO registro_actividad (id, accion) VALUES (1, 'acceso')");
        List<String> before = rows("SELECT * FROM registro_actividad ORDER BY 1");
        for (boolean recursive : new boolean[] {true, false}) {
            recursiveTriggers(recursive);
            rejects("UPDATE registro_actividad SET accion = 'acceso_fallido'", "no se modifica");
            rejects("DELETE FROM registro_actividad", "no se borra");
            rejects("REPLACE INTO registro_actividad (id, accion) VALUES (1, 'crear_respaldo')",
                    "ya existe");
        }
        unchanged("registro_actividad", before);
    }
}
