-- Schema v4 to v5 (P4, design C5): retention logs each backup it removes. Database runs it
-- after the v4 script, in one transaction that is checked before committing.

-- SQLite cannot change a CHECK, so the table is rebuilt with the same rows and ids.
CREATE TABLE registro_actividad_v5 (
    id          INTEGER PRIMARY KEY,
    usuario_id  INTEGER NOT NULL DEFAULT 1 REFERENCES usuario (id),
    accion      TEXT NOT NULL CHECK (accion IN (
                    'acceso', 'acceso_fallido',
                    'crear_paciente', 'editar_paciente', 'archivar_paciente',
                    'desarchivar_paciente',
                    'cerrar_nota', 'anular_nota', 'descartar_nota',
                    'cerrar_aclaratoria', 'descartar_aclaratoria',
                    'reprogramar_cita', 'cancelar_cita',
                    'adjuntar_documento', 'retirar_documento',
                    'crear_respaldo', 'restaurar_respaldo',
                    'cambiar_contrasena', 'recuperar_acceso', 'regenerar_codigo',
                    'editar_perfil', 'eliminar_respaldo')),
    entidad     TEXT CHECK (entidad IN
                    ('paciente', 'nota', 'aclaratoria', 'cita', 'documento', 'respaldo')),
    entidad_id  INTEGER CHECK (typeof(entidad_id) IN ('integer', 'null')),
    -- RQ-03: which column of pacientes changed, never its value.
    campo       TEXT CHECK (campo IN (
                    'nombre', 'apellido_paterno', 'apellido_materno', 'sexo',
                    'fecha_nacimiento', 'grupo_sanguineo', 'telefono', 'curp', 'correo',
                    'direccion', 'estado')),
    fecha       TEXT NOT NULL DEFAULT (datetime('now')),
    CHECK (campo IS NULL OR (accion = 'editar_paciente' AND entidad IS 'paciente'))
);

INSERT INTO registro_actividad_v5 (id, usuario_id, accion, entidad, entidad_id, campo, fecha)
SELECT id, usuario_id, accion, entidad, entidad_id, campo, fecha FROM registro_actividad;

DROP TABLE registro_actividad;
ALTER TABLE registro_actividad_v5 RENAME TO registro_actividad;

CREATE INDEX idx_actividad_fecha ON registro_actividad (fecha);

CREATE TRIGGER trg_actividad_update BEFORE UPDATE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se modifica'); END;

CREATE TRIGGER trg_actividad_delete BEFORE DELETE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se borra'); END;

CREATE TRIGGER trg_actividad_no_replace BEFORE INSERT ON registro_actividad
WHEN EXISTS (SELECT 1 FROM registro_actividad WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El registro ya existe'); END;

PRAGMA user_version = 5;
