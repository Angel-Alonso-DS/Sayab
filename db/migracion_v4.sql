-- Schema v3 to v4 (P3, design C4). Database runs it in one transaction, both to migrate a v3
-- database and to create a new one, so both end up identical. It is checked before committing.

-- U-C4-3: the name typed at login. Null only until the account is set up.
ALTER TABLE usuario ADD COLUMN usuario TEXT CHECK (usuario IS NULL OR trim(usuario) <> '');

-- New actions. SQLite cannot change a CHECK, so the table is rebuilt with the same rows and ids.
CREATE TABLE registro_actividad_v4 (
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
                    'editar_perfil')),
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

INSERT INTO registro_actividad_v4 (id, usuario_id, accion, entidad, entidad_id, campo, fecha)
SELECT id, usuario_id, accion, entidad, entidad_id, campo, fecha FROM registro_actividad;

DROP TABLE registro_actividad;
ALTER TABLE registro_actividad_v4 RENAME TO registro_actividad;

CREATE INDEX idx_actividad_fecha ON registro_actividad (fecha);

CREATE TRIGGER trg_actividad_update BEFORE UPDATE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se modifica'); END;

CREATE TRIGGER trg_actividad_delete BEFORE DELETE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se borra'); END;

CREATE TRIGGER trg_actividad_no_replace BEFORE INSERT ON registro_actividad
WHEN EXISTS (SELECT 1 FROM registro_actividad WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El registro ya existe'); END;

PRAGMA user_version = 4;
