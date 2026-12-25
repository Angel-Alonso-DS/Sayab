-- Sayab database schema, version 3 (milestone P1).
-- Built from Kanara v2 (db/esquema_kanara_v2.sql) and specification v0.5.
--
-- Connections must set PRAGMA foreign_keys = ON and recursive_triggers = ON. Immutability does
-- not depend on the latter: the "*_no_replace" triggers reject, before it happens, any insert or
-- update that would make REPLACE delete an existing row. As a consequence, upserts on those
-- tables are rejected too.
--
-- The triggers guard against mistakes of the application, not against someone who holds the
-- password and drops them with another tool.
--
-- Error messages are fixed texts: they never carry values (RNF-03).
-- CHECK passes when its expression is NULL, hence the coalesce() and IS in the constraints.
-- Record timestamps are UTC, 'YYYY-MM-DD HH:MM:SS' as given by datetime('now'); those of
-- closing, discarding, annulling and withdrawing are checked. Appointments use local time.

-- ---------------------------------------------------------------------------------------------
-- User and settings
-- ---------------------------------------------------------------------------------------------

-- RQ-12, D-023: the only doctor. No password and no roles until design C4.
CREATE TABLE usuario (
    id                  INTEGER PRIMARY KEY CHECK (id = 1),
    nombre              TEXT NOT NULL CHECK (trim(nombre) <> ''),
    cedula_profesional  TEXT NOT NULL CHECK (trim(cedula_profesional) <> ''),
    creado_en           TEXT NOT NULL DEFAULT (datetime('now')),
    actualizado_en      TEXT
);

-- RQ-20, RQ-31: a single row of settings.
CREATE TABLE configuracion (
    id                  INTEGER PRIMARY KEY CHECK (id = 1),
    duracion_cita_min   INTEGER NOT NULL DEFAULT 50
                            CHECK (typeof(duracion_cita_min) = 'integer' AND duracion_cita_min > 0),
    carpeta_respaldo    TEXT
);
INSERT INTO configuracion (id) VALUES (1);

-- ---------------------------------------------------------------------------------------------
-- Patients
-- ---------------------------------------------------------------------------------------------

-- RQ-01, RQ-02, RQ-05, RQ-15b (blood group lives only here).
CREATE TABLE pacientes (
    id                INTEGER PRIMARY KEY,
    nombre            TEXT NOT NULL CHECK (trim(nombre) <> ''),
    apellido_paterno  TEXT CHECK (trim(apellido_paterno) <> ''),
    apellido_materno  TEXT CHECK (trim(apellido_materno) <> ''),
    sexo              TEXT CHECK (sexo IN ('M', 'F', 'O')),
    fecha_nacimiento  TEXT CHECK (fecha_nacimiento IS date(fecha_nacimiento, '+0 days')),
    grupo_sanguineo   TEXT CHECK (grupo_sanguineo IN
                          ('O+', 'O-', 'A+', 'A-', 'B+', 'B-', 'AB+', 'AB-', 'desconocido')),
    telefono          TEXT NOT NULL CHECK (trim(telefono) <> ''),
    curp              TEXT UNIQUE CHECK (trim(curp) <> ''),
    correo            TEXT,
    direccion         TEXT,
    estado            TEXT NOT NULL DEFAULT 'incompleto'
                          CHECK (estado IN ('incompleto', 'activo', 'archivado')),
    estado_previo     TEXT CHECK (estado_previo IN ('incompleto', 'activo')),
    creado_en         TEXT NOT NULL DEFAULT (datetime('now')),
    actualizado_en    TEXT,
    -- RQ-05, D-025: unarchiving returns to the previous state.
    CHECK ((estado = 'archivado') = (estado_previo IS NOT NULL)),
    -- RQ-01: a patient that is, or was before archiving, active has all the mandatory data.
    CHECK (estado = 'incompleto' OR estado_previo IS 'incompleto' OR (
        coalesce(apellido_paterno, apellido_materno) IS NOT NULL
        AND sexo IS NOT NULL AND fecha_nacimiento IS NOT NULL AND grupo_sanguineo IS NOT NULL))
);
CREATE INDEX idx_pacientes_nombre ON pacientes (apellido_paterno, apellido_materno, nombre);

-- RQ-05: a patient is never born archived.
CREATE TRIGGER trg_pacientes_insert BEFORE INSERT ON pacientes
WHEN new.estado = 'archivado'
BEGIN SELECT RAISE(ABORT, 'Un paciente no se puede crear archivado'); END;

-- RQ-02, RQ-05: state transitions.
CREATE TRIGGER trg_pacientes_estado BEFORE UPDATE ON pacientes
WHEN (old.estado = 'activo' AND new.estado = 'incompleto')
    OR (old.estado <> 'archivado' AND new.estado = 'archivado'
        AND new.estado_previo IS NOT old.estado)
    OR (old.estado = 'archivado' AND new.estado <> 'archivado'
        AND new.estado IS NOT old.estado_previo)
    OR (old.estado = 'archivado' AND new.estado = 'archivado'
        AND new.estado_previo IS NOT old.estado_previo)
BEGIN SELECT RAISE(ABORT, 'Cambio de estado de paciente no permitido'); END;

-- RNF-04: patients are archived, never deleted.
CREATE TRIGGER trg_pacientes_delete BEFORE DELETE ON pacientes
BEGIN SELECT RAISE(ABORT, 'Un paciente no se puede borrar'); END;

CREATE TRIGGER trg_pacientes_no_replace BEFORE INSERT ON pacientes
WHEN EXISTS (SELECT 1 FROM pacientes WHERE id = new.id OR curp = new.curp)
BEGIN SELECT RAISE(ABORT, 'El paciente ya existe'); END;

CREATE TRIGGER trg_pacientes_no_replace_update BEFORE UPDATE ON pacientes
WHEN new.id IS NOT old.id
    OR EXISTS (SELECT 1 FROM pacientes WHERE id <> old.id AND curp = new.curp)
BEGIN SELECT RAISE(ABORT, 'El paciente ya existe'); END;

-- ---------------------------------------------------------------------------------------------
-- History (antecedentes): rows are added; the only change is to withdraw one, once.
-- ---------------------------------------------------------------------------------------------

-- RQ-08, RQ-15, RQ-15b, RQ-16, RQ-19.
CREATE TABLE antecedentes (
    id             INTEGER PRIMARY KEY,
    paciente_id    INTEGER NOT NULL REFERENCES pacientes (id),
    categoria      TEXT NOT NULL
                       CHECK (categoria IN ('heredofamiliar', 'patologico', 'no_patologico')),
    tipo           TEXT,
    parentesco     TEXT,
    descripcion    TEXT NOT NULL CHECK (trim(descripcion) <> ''),
    fecha          TEXT CHECK (fecha IS date(fecha, '+0 days')),
    reemplaza_id   INTEGER UNIQUE REFERENCES antecedentes (id) CHECK (reemplaza_id <> id),
    creado_en      TEXT NOT NULL DEFAULT (datetime('now')),
    retirado_en    TEXT,
    motivo_retiro  TEXT,
    CHECK (CASE categoria
        WHEN 'heredofamiliar' THEN tipo IS NULL
        WHEN 'patologico' THEN coalesce(tipo IN ('cronica', 'quirurgico', 'hospitalizacion',
            'traumatismo', 'transfusion', 'otro'), 0)
        ELSE coalesce(tipo IN ('tabaco', 'alcohol', 'otras_sustancias', 'alimentacion',
            'religion', 'inmunizaciones', 'otro'), 0)
    END),
    CHECK (CASE categoria
        WHEN 'heredofamiliar' THEN coalesce(trim(parentesco), '') <> ''
        ELSE parentesco IS NULL
    END),
    CHECK (retirado_en IS datetime(retirado_en, '+0 seconds')),
    CHECK ((retirado_en IS NULL) = (motivo_retiro IS NULL)),
    CHECK (motivo_retiro IS NULL OR trim(motivo_retiro) <> '')
);
CREATE INDEX idx_antecedentes_paciente ON antecedentes (paciente_id);

-- RQ-19: a row is born in force and may only replace one of the same patient still in force.
CREATE TRIGGER trg_antecedentes_insert BEFORE INSERT ON antecedentes
WHEN new.retirado_en IS NOT NULL OR (new.reemplaza_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM antecedentes WHERE id = new.reemplaza_id
        AND paciente_id = new.paciente_id AND retirado_en IS NULL))
BEGIN SELECT RAISE(ABORT, 'Antecedente nuevo no permitido'); END;

CREATE TRIGGER trg_antecedentes_update BEFORE UPDATE ON antecedentes
WHEN NOT (old.retirado_en IS NULL AND new.retirado_en IS NOT NULL
    AND new.id IS old.id AND new.paciente_id IS old.paciente_id
    AND new.categoria IS old.categoria AND new.tipo IS old.tipo
    AND new.parentesco IS old.parentesco AND new.descripcion IS old.descripcion
    AND new.fecha IS old.fecha AND new.reemplaza_id IS old.reemplaza_id
    AND new.creado_en IS old.creado_en)
BEGIN SELECT RAISE(ABORT, 'Un antecedente solo se puede retirar, una vez'); END;

CREATE TRIGGER trg_antecedentes_delete BEFORE DELETE ON antecedentes
BEGIN SELECT RAISE(ABORT, 'Un antecedente no se puede borrar'); END;

CREATE TRIGGER trg_antecedentes_no_replace BEFORE INSERT ON antecedentes
WHEN EXISTS (SELECT 1 FROM antecedentes WHERE id = new.id OR reemplaza_id = new.reemplaza_id)
BEGIN SELECT RAISE(ABORT, 'El antecedente ya existe'); END;

-- RQ-19: in force means neither withdrawn nor replaced by another row.
CREATE VIEW antecedentes_vigentes AS
SELECT * FROM antecedentes AS t
WHERE t.retirado_en IS NULL
    AND NOT EXISTS (SELECT 1 FROM antecedentes AS r WHERE r.reemplaza_id = t.id);

-- RQ-16, RQ-19.
CREATE TABLE alergias (
    id             INTEGER PRIMARY KEY,
    paciente_id    INTEGER NOT NULL REFERENCES pacientes (id),
    sustancia      TEXT NOT NULL CHECK (trim(sustancia) <> ''),
    reaccion       TEXT,
    severidad      TEXT CHECK (severidad IN ('leve', 'moderada', 'grave', 'desconocida')),
    reemplaza_id   INTEGER UNIQUE REFERENCES alergias (id) CHECK (reemplaza_id <> id),
    creado_en      TEXT NOT NULL DEFAULT (datetime('now')),
    retirado_en    TEXT,
    motivo_retiro  TEXT,
    CHECK (retirado_en IS datetime(retirado_en, '+0 seconds')),
    CHECK ((retirado_en IS NULL) = (motivo_retiro IS NULL)),
    CHECK (motivo_retiro IS NULL OR trim(motivo_retiro) <> '')
);
CREATE INDEX idx_alergias_paciente ON alergias (paciente_id);

CREATE TRIGGER trg_alergias_insert BEFORE INSERT ON alergias
WHEN new.retirado_en IS NOT NULL OR (new.reemplaza_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM alergias WHERE id = new.reemplaza_id
        AND paciente_id = new.paciente_id AND retirado_en IS NULL))
BEGIN SELECT RAISE(ABORT, 'Alergia nueva no permitida'); END;

CREATE TRIGGER trg_alergias_update BEFORE UPDATE ON alergias
WHEN NOT (old.retirado_en IS NULL AND new.retirado_en IS NOT NULL
    AND new.id IS old.id AND new.paciente_id IS old.paciente_id
    AND new.sustancia IS old.sustancia AND new.reaccion IS old.reaccion
    AND new.severidad IS old.severidad AND new.reemplaza_id IS old.reemplaza_id
    AND new.creado_en IS old.creado_en)
BEGIN SELECT RAISE(ABORT, 'Una alergia solo se puede retirar, una vez'); END;

CREATE TRIGGER trg_alergias_delete BEFORE DELETE ON alergias
BEGIN SELECT RAISE(ABORT, 'Una alergia no se puede borrar'); END;

CREATE TRIGGER trg_alergias_no_replace BEFORE INSERT ON alergias
WHEN EXISTS (SELECT 1 FROM alergias WHERE id = new.id OR reemplaza_id = new.reemplaza_id)
BEGIN SELECT RAISE(ABORT, 'La alergia ya existe'); END;

-- RQ-19: in force means neither withdrawn nor replaced by another row.
CREATE VIEW alergias_vigentes AS
SELECT * FROM alergias AS t
WHERE t.retirado_en IS NULL
    AND NOT EXISTS (SELECT 1 FROM alergias AS r WHERE r.reemplaza_id = t.id);

-- RQ-18, RQ-19: every study is kept.
CREATE TABLE tamizajes (
    id             INTEGER PRIMARY KEY,
    paciente_id    INTEGER NOT NULL REFERENCES pacientes (id),
    tipo           TEXT NOT NULL CHECK (tipo IN ('pap', 'mastografia')),
    fecha          TEXT NOT NULL CHECK (fecha IS date(fecha, '+0 days')),
    resultado      TEXT NOT NULL CHECK (trim(resultado) <> ''),
    reemplaza_id   INTEGER UNIQUE REFERENCES tamizajes (id) CHECK (reemplaza_id <> id),
    creado_en      TEXT NOT NULL DEFAULT (datetime('now')),
    retirado_en    TEXT,
    motivo_retiro  TEXT,
    CHECK (retirado_en IS datetime(retirado_en, '+0 seconds')),
    CHECK ((retirado_en IS NULL) = (motivo_retiro IS NULL)),
    CHECK (motivo_retiro IS NULL OR trim(motivo_retiro) <> '')
);
CREATE INDEX idx_tamizajes_paciente ON tamizajes (paciente_id);

CREATE TRIGGER trg_tamizajes_insert BEFORE INSERT ON tamizajes
WHEN new.retirado_en IS NOT NULL OR (new.reemplaza_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM tamizajes WHERE id = new.reemplaza_id
        AND paciente_id = new.paciente_id AND retirado_en IS NULL))
BEGIN SELECT RAISE(ABORT, 'Tamizaje nuevo no permitido'); END;

CREATE TRIGGER trg_tamizajes_update BEFORE UPDATE ON tamizajes
WHEN NOT (old.retirado_en IS NULL AND new.retirado_en IS NOT NULL
    AND new.id IS old.id AND new.paciente_id IS old.paciente_id
    AND new.tipo IS old.tipo AND new.fecha IS old.fecha AND new.resultado IS old.resultado
    AND new.reemplaza_id IS old.reemplaza_id AND new.creado_en IS old.creado_en)
BEGIN SELECT RAISE(ABORT, 'Un tamizaje solo se puede retirar, una vez'); END;

CREATE TRIGGER trg_tamizajes_delete BEFORE DELETE ON tamizajes
BEGIN SELECT RAISE(ABORT, 'Un tamizaje no se puede borrar'); END;

CREATE TRIGGER trg_tamizajes_no_replace BEFORE INSERT ON tamizajes
WHEN EXISTS (SELECT 1 FROM tamizajes WHERE id = new.id OR reemplaza_id = new.reemplaza_id)
BEGIN SELECT RAISE(ABORT, 'El tamizaje ya existe'); END;

-- RQ-19: in force means neither withdrawn nor replaced by another row.
CREATE VIEW tamizajes_vigentes AS
SELECT * FROM tamizajes AS t
WHERE t.retirado_en IS NULL
    AND NOT EXISTS (SELECT 1 FROM tamizajes AS r WHERE r.reemplaza_id = t.id);

-- RQ-17, RQ-19: snapshots. The one in force is the latest; no field is mandatory.
CREATE TABLE gineco_obstetricos (
    id                       INTEGER PRIMARY KEY,
    paciente_id              INTEGER NOT NULL REFERENCES pacientes (id),
    menarca_edad             INTEGER CHECK (menarca_edad >= 0),
    ciclos                   TEXT,
    fur                      TEXT CHECK (fur IS date(fur, '+0 days')),
    ivsa_edad                INTEGER CHECK (ivsa_edad >= 0),
    gestas                   INTEGER CHECK (gestas >= 0),
    partos                   INTEGER CHECK (partos >= 0),
    cesareas                 INTEGER CHECK (cesareas >= 0),
    abortos                  INTEGER CHECK (abortos >= 0),
    metodo_planificacion     TEXT,
    parejas_sexuales         INTEGER CHECK (parejas_sexuales >= 0),
    its                      TEXT,
    creado_en                TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX idx_gineco_paciente ON gineco_obstetricos (paciente_id);

CREATE TRIGGER trg_gineco_update BEFORE UPDATE ON gineco_obstetricos
BEGIN SELECT RAISE(ABORT, 'Los datos gineco-obstetricos no se modifican'); END;

CREATE TRIGGER trg_gineco_delete BEFORE DELETE ON gineco_obstetricos
BEGIN SELECT RAISE(ABORT, 'Los datos gineco-obstetricos no se borran'); END;

CREATE TRIGGER trg_gineco_no_replace BEFORE INSERT ON gineco_obstetricos
WHEN EXISTS (SELECT 1 FROM gineco_obstetricos WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El registro ya existe'); END;

-- ---------------------------------------------------------------------------------------------
-- Appointments
-- ---------------------------------------------------------------------------------------------

-- RQ-20, RQ-23, RQ-25. Local time, 'YYYY-MM-DD HH:MM'.
CREATE TABLE citas (
    id            INTEGER PRIMARY KEY,
    paciente_id   INTEGER NOT NULL REFERENCES pacientes (id),
    inicio        TEXT NOT NULL
                      CHECK (inicio IS strftime('%Y-%m-%d %H:%M', inicio, '+0 minutes')),
    duracion_min  INTEGER NOT NULL
                      CHECK (typeof(duracion_min) = 'integer' AND duracion_min > 0),
    fin           TEXT GENERATED ALWAYS AS
                      (strftime('%Y-%m-%d %H:%M', inicio, '+' || duracion_min || ' minutes'))
                      STORED,
    estado        TEXT NOT NULL DEFAULT 'pendiente'
                      CHECK (estado IN ('pendiente', 'realizada', 'no_se_presento', 'cancelada')),
    creado_en     TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX idx_citas_inicio ON citas (inicio);
CREATE INDEX idx_citas_paciente ON citas (paciente_id);

-- RQ-20, RQ-23: born pending, with the configured duration.
CREATE TRIGGER trg_citas_insert BEFORE INSERT ON citas
WHEN new.estado <> 'pendiente'
    OR new.duracion_min IS NOT (SELECT duracion_cita_min FROM configuracion)
BEGIN SELECT RAISE(ABORT, 'Cita nueva no permitida'); END;

-- RQ-22, RQ-23: only a pending appointment changes; rescheduling keeps it pending.
CREATE TRIGGER trg_citas_update BEFORE UPDATE ON citas
WHEN old.estado <> 'pendiente'
    OR new.id IS NOT old.id OR new.paciente_id IS NOT old.paciente_id
    OR new.duracion_min IS NOT old.duracion_min OR new.creado_en IS NOT old.creado_en
    OR (new.inicio IS NOT old.inicio AND new.estado <> 'pendiente')
BEGIN SELECT RAISE(ABORT, 'Cambio de cita no permitido'); END;

-- RQ-25: whole intervals of appointments not cancelled never overlap; touching is allowed.
CREATE TRIGGER trg_citas_traslape_insert AFTER INSERT ON citas
WHEN new.estado <> 'cancelada' AND EXISTS (SELECT 1 FROM citas
    WHERE id <> new.id AND estado <> 'cancelada' AND inicio < new.fin AND fin > new.inicio)
BEGIN SELECT RAISE(ABORT, 'El horario se encima con otra cita'); END;

CREATE TRIGGER trg_citas_traslape_update AFTER UPDATE ON citas
WHEN new.estado <> 'cancelada' AND EXISTS (SELECT 1 FROM citas
    WHERE id <> new.id AND estado <> 'cancelada' AND inicio < new.fin AND fin > new.inicio)
BEGIN SELECT RAISE(ABORT, 'El horario se encima con otra cita'); END;

CREATE TRIGGER trg_citas_delete BEFORE DELETE ON citas
BEGIN SELECT RAISE(ABORT, 'Una cita no se puede borrar'); END;

CREATE TRIGGER trg_citas_no_replace BEFORE INSERT ON citas
WHEN EXISTS (SELECT 1 FROM citas WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'La cita ya existe'); END;

-- RQ-22: history of reschedules, written by the trigger below.
CREATE TABLE citas_reprogramaciones (
    id               INTEGER PRIMARY KEY,
    cita_id          INTEGER NOT NULL REFERENCES citas (id),
    inicio_anterior  TEXT NOT NULL,
    inicio_nuevo     TEXT NOT NULL,
    creado_en        TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX idx_reprogramaciones_cita ON citas_reprogramaciones (cita_id);

CREATE TRIGGER trg_citas_reprogramacion AFTER UPDATE OF inicio ON citas
WHEN new.inicio IS NOT old.inicio
BEGIN
    INSERT INTO citas_reprogramaciones (cita_id, inicio_anterior, inicio_nuevo)
    VALUES (new.id, old.inicio, new.inicio);
END;

CREATE TRIGGER trg_reprogramaciones_update BEFORE UPDATE ON citas_reprogramaciones
BEGIN SELECT RAISE(ABORT, 'El historial de citas no se modifica'); END;

CREATE TRIGGER trg_reprogramaciones_delete BEFORE DELETE ON citas_reprogramaciones
BEGIN SELECT RAISE(ABORT, 'El historial de citas no se borra'); END;

CREATE TRIGGER trg_reprogramaciones_no_replace BEFORE INSERT ON citas_reprogramaciones
WHEN EXISTS (SELECT 1 FROM citas_reprogramaciones WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El registro ya existe'); END;

-- ---------------------------------------------------------------------------------------------
-- Notes
-- ---------------------------------------------------------------------------------------------

-- RQ-09, RQ-10, RQ-12, RQ-13, RQ-43. The signer's name and licence are copied when closing, so
-- that editing the profile does not change signed notes.
CREATE TABLE notas (
    id                        INTEGER PRIMARY KEY,
    paciente_id               INTEGER NOT NULL REFERENCES pacientes (id),
    tipo                      TEXT NOT NULL CHECK (tipo IN ('primera', 'subsecuente')),
    cita_id                   INTEGER REFERENCES citas (id),
    motivo                    TEXT,
    padecimiento_actual       TEXT,
    interrogatorio_aparatos   TEXT,
    evolucion                 TEXT,
    exploracion_fisica        TEXT,
    resultados_estudios       TEXT,
    diagnostico               TEXT,
    tratamiento               TEXT,
    plan                      TEXT,
    pronostico                TEXT,
    estado                    TEXT NOT NULL DEFAULT 'borrador'
                                  CHECK (estado IN ('borrador', 'cerrada', 'descartada')),
    creado_en                 TEXT NOT NULL DEFAULT (datetime('now')),
    cerrada_en                TEXT,
    firmada_por               INTEGER REFERENCES usuario (id),
    firmante_nombre           TEXT,
    firmante_cedula           TEXT,
    hash_contenido            TEXT,
    descartada_en             TEXT,
    anulada_en                TEXT,
    motivo_anulacion          TEXT,
    CHECK (cerrada_en IS datetime(cerrada_en, '+0 seconds')),
    CHECK (descartada_en IS datetime(descartada_en, '+0 seconds')),
    CHECK (anulada_en IS datetime(anulada_en, '+0 seconds')),
    -- RQ-43: only the first note has these sections.
    CHECK (tipo = 'primera'
        OR (padecimiento_actual IS NULL AND interrogatorio_aparatos IS NULL)),
    -- RQ-10, RQ-12: closing data is complete on a closed note and absent otherwise.
    CHECK (CASE estado
        WHEN 'cerrada' THEN coalesce(trim(cerrada_en), '') <> '' AND firmada_por IS NOT NULL
            AND firmante_nombre IS NOT NULL AND firmante_cedula IS NOT NULL
            AND coalesce(trim(hash_contenido), '') <> ''
        ELSE cerrada_en IS NULL AND firmada_por IS NULL AND firmante_nombre IS NULL
            AND firmante_cedula IS NULL AND hash_contenido IS NULL
    END),
    CHECK ((estado = 'descartada') = (descartada_en IS NOT NULL)),
    -- RQ-13: only a closed note is annulled, always with a reason.
    CHECK ((anulada_en IS NULL) = (motivo_anulacion IS NULL)),
    CHECK (anulada_en IS NULL OR (estado = 'cerrada' AND trim(motivo_anulacion) <> ''))
);
CREATE INDEX idx_notas_paciente ON notas (paciente_id, creado_en);
-- RQ-43: one first note in force per patient; discarded and annulled ones do not count.
CREATE UNIQUE INDEX idx_notas_primera ON notas (paciente_id)
    WHERE tipo = 'primera' AND estado <> 'descartada' AND anulada_en IS NULL;
-- RQ-24: one note in force per appointment.
CREATE UNIQUE INDEX idx_notas_cita ON notas (cita_id)
    WHERE estado <> 'descartada' AND anulada_en IS NULL;

-- RQ-10: every note starts as a draft, so closing always goes through the checks below.
CREATE TRIGGER trg_notas_insert BEFORE INSERT ON notas
WHEN new.estado <> 'borrador'
BEGIN SELECT RAISE(ABORT, 'Una nota se crea como borrador'); END;

-- RQ-24, D-026: a note is linked to a pending or done appointment of its own patient.
CREATE TRIGGER trg_notas_cita_insert BEFORE INSERT ON notas
WHEN new.cita_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM citas
    WHERE id = new.cita_id AND paciente_id = new.paciente_id
        AND estado IN ('pendiente', 'realizada'))
BEGIN SELECT RAISE(ABORT, 'La cita no es del paciente o no admite notas'); END;

CREATE TRIGGER trg_notas_cita_update BEFORE UPDATE OF cita_id ON notas
WHEN old.estado = 'borrador' AND new.cita_id IS NOT old.cita_id AND new.cita_id IS NOT NULL
    AND NOT EXISTS (SELECT 1 FROM citas
        WHERE id = new.cita_id AND paciente_id = new.paciente_id
            AND estado IN ('pendiente', 'realizada'))
BEGIN SELECT RAISE(ABORT, 'La cita no es del paciente o no admite notas'); END;

-- D-025: a discarded note keeps its content and never changes again.
CREATE TRIGGER trg_notas_descartada BEFORE UPDATE ON notas
WHEN old.estado = 'descartada'
BEGIN SELECT RAISE(ABORT, 'Una nota descartada no se puede modificar'); END;

-- RQ-10, RQ-13: the only change of a closed note is its annulment, once.
CREATE TRIGGER trg_notas_cerrada BEFORE UPDATE ON notas
WHEN old.estado = 'cerrada' AND NOT (old.anulada_en IS NULL AND new.anulada_en IS NOT NULL
    AND new.id IS old.id AND new.paciente_id IS old.paciente_id AND new.tipo IS old.tipo
    AND new.cita_id IS old.cita_id AND new.motivo IS old.motivo
    AND new.padecimiento_actual IS old.padecimiento_actual
    AND new.interrogatorio_aparatos IS old.interrogatorio_aparatos
    AND new.evolucion IS old.evolucion AND new.exploracion_fisica IS old.exploracion_fisica
    AND new.resultados_estudios IS old.resultados_estudios
    AND new.diagnostico IS old.diagnostico AND new.tratamiento IS old.tratamiento
    AND new.plan IS old.plan AND new.pronostico IS old.pronostico
    AND new.estado IS old.estado AND new.creado_en IS old.creado_en
    AND new.cerrada_en IS old.cerrada_en AND new.firmada_por IS old.firmada_por
    AND new.firmante_nombre IS old.firmante_nombre
    AND new.firmante_cedula IS old.firmante_cedula
    AND new.hash_contenido IS old.hash_contenido AND new.descartada_en IS old.descartada_en)
BEGIN SELECT RAISE(ABORT, 'Una nota cerrada solo se puede anular, una vez'); END;

-- What a draft may not change: its identity; and it is closed before it is annulled.
CREATE TRIGGER trg_notas_borrador BEFORE UPDATE ON notas
WHEN old.estado = 'borrador' AND (new.id IS NOT old.id OR new.paciente_id IS NOT old.paciente_id
    OR new.tipo IS NOT old.tipo OR new.creado_en IS NOT old.creado_en
    OR new.anulada_en IS NOT NULL)
BEGIN SELECT RAISE(ABORT, 'Cambio de borrador no permitido'); END;

-- RQ-02, RQ-12, D-026: conditions to close. Vital signs are one of the sections (RQ-09).
CREATE TRIGGER trg_notas_cierre BEFORE UPDATE ON notas
WHEN old.estado = 'borrador' AND new.estado = 'cerrada'
BEGIN
    SELECT RAISE(ABORT, 'No se cierra una nota de un paciente con datos incompletos')
    WHERE EXISTS (SELECT 1 FROM pacientes WHERE id = new.paciente_id
        AND (estado = 'incompleto' OR estado_previo IS 'incompleto'));
    SELECT RAISE(ABORT, 'No se cierra una nota vacia')
    WHERE coalesce(trim(new.motivo, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.padecimiento_actual, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.interrogatorio_aparatos, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.evolucion, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.exploracion_fisica, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.resultados_estudios, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.diagnostico, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.tratamiento, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.plan, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND coalesce(trim(new.pronostico, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
        AND NOT EXISTS (SELECT 1 FROM signos_vitales WHERE nota_id = new.id AND (
            NOT (coalesce(trim(presion_arterial, char(9, 10, 11, 12, 13, 32, 160)), '') = '')
            OR frecuencia_cardiaca IS NOT NULL
            OR frecuencia_respiratoria IS NOT NULL
            OR temperatura_c IS NOT NULL
            OR saturacion_oxigeno IS NOT NULL
            OR peso_kg IS NOT NULL
            OR talla_cm IS NOT NULL));
    SELECT RAISE(ABORT, 'La firma no coincide con el perfil')
    WHERE NOT EXISTS (SELECT 1 FROM usuario WHERE id = new.firmada_por
        AND nombre = new.firmante_nombre AND cedula_profesional = new.firmante_cedula);
END;

CREATE TRIGGER trg_notas_delete BEFORE DELETE ON notas
BEGIN SELECT RAISE(ABORT, 'Una nota no se puede borrar'); END;

-- RQ-23, RQ-24: an appointment with a note in force was attended.
CREATE TRIGGER trg_citas_con_nota BEFORE UPDATE OF estado ON citas
WHEN new.estado IN ('cancelada', 'no_se_presento') AND EXISTS (SELECT 1 FROM notas
    WHERE cita_id = old.id AND estado <> 'descartada' AND anulada_en IS NULL)
BEGIN SELECT RAISE(ABORT, 'La cita tiene una nota vigente'); END;

CREATE TRIGGER trg_notas_no_replace BEFORE INSERT ON notas
WHEN EXISTS (SELECT 1 FROM notas WHERE id = new.id)
    OR (new.tipo = 'primera' AND EXISTS (SELECT 1 FROM notas WHERE paciente_id = new.paciente_id
        AND tipo = 'primera' AND estado <> 'descartada' AND anulada_en IS NULL))
    OR EXISTS (SELECT 1 FROM notas WHERE cita_id = new.cita_id
        AND estado <> 'descartada' AND anulada_en IS NULL)
BEGIN SELECT RAISE(ABORT, 'La nota ya existe'); END;

CREATE TRIGGER trg_notas_no_replace_update BEFORE UPDATE OF cita_id ON notas
WHEN EXISTS (SELECT 1 FROM notas WHERE id <> old.id AND cita_id = new.cita_id
    AND estado <> 'descartada' AND anulada_en IS NULL)
BEGIN SELECT RAISE(ABORT, 'La cita ya tiene una nota'); END;

-- RQ-14: at most one set per note. The body mass index is computed, never stored.
CREATE TABLE signos_vitales (
    nota_id                  INTEGER PRIMARY KEY REFERENCES notas (id),
    presion_arterial         TEXT,
    frecuencia_cardiaca      INTEGER CHECK (frecuencia_cardiaca > 0),
    frecuencia_respiratoria  INTEGER CHECK (frecuencia_respiratoria > 0),
    temperatura_c            REAL,
    saturacion_oxigeno       INTEGER CHECK (saturacion_oxigeno BETWEEN 0 AND 100),
    peso_kg                  REAL CHECK (peso_kg > 0),
    talla_cm                 REAL CHECK (talla_cm > 0)
);

-- RQ-10: vital signs are part of the note and change only while it is a draft.
CREATE TRIGGER trg_signos_insert BEFORE INSERT ON signos_vitales
WHEN EXISTS (SELECT 1 FROM notas WHERE id = new.nota_id AND estado <> 'borrador')
BEGIN SELECT RAISE(ABORT, 'La nota ya no admite cambios'); END;

CREATE TRIGGER trg_signos_update BEFORE UPDATE ON signos_vitales
WHEN new.nota_id IS NOT old.nota_id
    OR EXISTS (SELECT 1 FROM notas WHERE id = old.nota_id AND estado <> 'borrador')
BEGIN SELECT RAISE(ABORT, 'La nota ya no admite cambios'); END;

-- RNF-04: a value is cleared by updating it, never by deleting the row.
CREATE TRIGGER trg_signos_delete BEFORE DELETE ON signos_vitales
BEGIN SELECT RAISE(ABORT, 'Los signos vitales no se borran'); END;

CREATE TRIGGER trg_signos_no_replace BEFORE INSERT ON signos_vitales
WHEN EXISTS (SELECT 1 FROM signos_vitales WHERE nota_id = new.nota_id)
BEGIN SELECT RAISE(ABORT, 'La nota ya tiene signos vitales'); END;

-- RQ-13: addenda of closed notes, with their own draft and closing.
CREATE TABLE notas_aclaratorias (
    id               INTEGER PRIMARY KEY,
    nota_id          INTEGER NOT NULL REFERENCES notas (id),
    contenido        TEXT,
    estado           TEXT NOT NULL DEFAULT 'borrador'
                         CHECK (estado IN ('borrador', 'cerrada', 'descartada')),
    creado_en        TEXT NOT NULL DEFAULT (datetime('now')),
    cerrada_en       TEXT,
    firmada_por      INTEGER REFERENCES usuario (id),
    firmante_nombre  TEXT,
    firmante_cedula  TEXT,
    hash_contenido   TEXT,
    descartada_en    TEXT,
    CHECK (cerrada_en IS datetime(cerrada_en, '+0 seconds')),
    CHECK (descartada_en IS datetime(descartada_en, '+0 seconds')),
    CHECK (CASE estado
        WHEN 'cerrada' THEN coalesce(trim(cerrada_en), '') <> '' AND firmada_por IS NOT NULL
            AND firmante_nombre IS NOT NULL AND firmante_cedula IS NOT NULL
            AND coalesce(trim(hash_contenido), '') <> ''
        ELSE cerrada_en IS NULL AND firmada_por IS NULL AND firmante_nombre IS NULL
            AND firmante_cedula IS NULL AND hash_contenido IS NULL
    END),
    CHECK ((estado = 'descartada') = (descartada_en IS NOT NULL))
);
CREATE INDEX idx_aclaratorias_nota ON notas_aclaratorias (nota_id);

-- RQ-13, D-025: a draft, on a closed note that is not annulled.
CREATE TRIGGER trg_aclaratorias_insert BEFORE INSERT ON notas_aclaratorias
WHEN new.estado <> 'borrador' OR NOT EXISTS (SELECT 1 FROM notas
    WHERE id = new.nota_id AND estado = 'cerrada' AND anulada_en IS NULL)
BEGIN SELECT RAISE(ABORT, 'Solo se aclara una nota cerrada y no anulada'); END;

-- RQ-13: closed and discarded addenda never change. If the note was annulled after the draft
-- was written, the draft can only be discarded.
CREATE TRIGGER trg_aclaratorias_update BEFORE UPDATE ON notas_aclaratorias
WHEN old.estado <> 'borrador'
    OR new.id IS NOT old.id OR new.nota_id IS NOT old.nota_id
    OR new.creado_en IS NOT old.creado_en
    OR (new.estado <> 'descartada'
        AND EXISTS (SELECT 1 FROM notas WHERE id = old.nota_id AND anulada_en IS NOT NULL))
BEGIN SELECT RAISE(ABORT, 'Cambio de nota aclaratoria no permitido'); END;

CREATE TRIGGER trg_aclaratorias_firma BEFORE UPDATE ON notas_aclaratorias
WHEN old.estado = 'borrador' AND new.estado = 'cerrada'
    AND NOT EXISTS (SELECT 1 FROM usuario WHERE id = new.firmada_por
    AND nombre = new.firmante_nombre AND cedula_profesional = new.firmante_cedula)
BEGIN SELECT RAISE(ABORT, 'La firma no coincide con el perfil'); END;

-- D-026: an addendum is not closed without content.
CREATE TRIGGER trg_aclaratorias_contenido BEFORE UPDATE ON notas_aclaratorias
WHEN old.estado = 'borrador' AND new.estado = 'cerrada'
    AND coalesce(trim(new.contenido, char(9, 10, 11, 12, 13, 32, 160)), '') = ''
BEGIN SELECT RAISE(ABORT, 'No se cierra una nota aclaratoria vacia'); END;

CREATE TRIGGER trg_aclaratorias_delete BEFORE DELETE ON notas_aclaratorias
BEGIN SELECT RAISE(ABORT, 'Una nota aclaratoria no se puede borrar'); END;

CREATE TRIGGER trg_aclaratorias_no_replace BEFORE INSERT ON notas_aclaratorias
WHEN EXISTS (SELECT 1 FROM notas_aclaratorias WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'La nota aclaratoria ya existe'); END;

-- ---------------------------------------------------------------------------------------------
-- Documents
-- ---------------------------------------------------------------------------------------------

-- RQ-26, RQ-28 (still proposed): the files live on disk (RNF-08).
CREATE TABLE documentos (
    id               INTEGER PRIMARY KEY,
    paciente_id      INTEGER NOT NULL REFERENCES pacientes (id),
    nota_id          INTEGER REFERENCES notas (id),
    aclaratoria_id   INTEGER REFERENCES notas_aclaratorias (id),
    nombre_archivo   TEXT NOT NULL CHECK (trim(nombre_archivo) <> ''),
    ruta_archivo     TEXT NOT NULL CHECK (trim(ruta_archivo) <> ''),
    tipo             TEXT,
    tamano_bytes     INTEGER,
    hash_integridad  TEXT,
    mime_type        TEXT,
    fecha_subida     TEXT NOT NULL DEFAULT (datetime('now')),
    retirado_en      TEXT,
    motivo_retiro    TEXT,
    CHECK (nota_id IS NULL OR aclaratoria_id IS NULL),
    CHECK (retirado_en IS datetime(retirado_en, '+0 seconds')),
    CHECK ((retirado_en IS NULL) = (motivo_retiro IS NULL)),
    CHECK (motivo_retiro IS NULL OR trim(motivo_retiro) <> '')
);
CREATE INDEX idx_documentos_paciente ON documentos (paciente_id);

-- RQ-26: linked only when attached, to a draft of the same patient.
CREATE TRIGGER trg_documentos_insert BEFORE INSERT ON documentos
WHEN new.retirado_en IS NOT NULL
    OR (new.nota_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM notas
        WHERE id = new.nota_id AND paciente_id = new.paciente_id AND estado = 'borrador'))
    OR (new.aclaratoria_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM notas_aclaratorias a
        JOIN notas n ON n.id = a.nota_id WHERE a.id = new.aclaratoria_id
        AND n.paciente_id = new.paciente_id AND a.estado = 'borrador'))
BEGIN SELECT RAISE(ABORT, 'Solo se liga un documento a un borrador del mismo paciente'); END;

-- RQ-28: the link and the data never change; a document is only withdrawn.
CREATE TRIGGER trg_documentos_update BEFORE UPDATE ON documentos
WHEN NOT (old.retirado_en IS NULL AND new.retirado_en IS NOT NULL
    AND new.id IS old.id AND new.paciente_id IS old.paciente_id
    AND new.nota_id IS old.nota_id AND new.aclaratoria_id IS old.aclaratoria_id
    AND new.nombre_archivo IS old.nombre_archivo AND new.ruta_archivo IS old.ruta_archivo
    AND new.tipo IS old.tipo AND new.tamano_bytes IS old.tamano_bytes
    AND new.hash_integridad IS old.hash_integridad AND new.mime_type IS old.mime_type
    AND new.fecha_subida IS old.fecha_subida)
BEGIN SELECT RAISE(ABORT, 'Un documento solo se puede retirar, una vez'); END;

CREATE TRIGGER trg_documentos_delete BEFORE DELETE ON documentos
BEGIN SELECT RAISE(ABORT, 'Un documento no se puede borrar'); END;

CREATE TRIGGER trg_documentos_no_replace BEFORE INSERT ON documentos
WHEN EXISTS (SELECT 1 FROM documentos WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El documento ya existe'); END;

-- ---------------------------------------------------------------------------------------------
-- Audit log and backups
-- ---------------------------------------------------------------------------------------------

-- RQ-03, RQ-34, RNF-03: closed lists and identifiers only, no free text.
CREATE TABLE registro_actividad (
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
                    'crear_respaldo', 'restaurar_respaldo')),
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
CREATE INDEX idx_actividad_fecha ON registro_actividad (fecha);

CREATE TRIGGER trg_actividad_update BEFORE UPDATE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se modifica'); END;

CREATE TRIGGER trg_actividad_delete BEFORE DELETE ON registro_actividad
BEGIN SELECT RAISE(ABORT, 'La bitacora no se borra'); END;

CREATE TRIGGER trg_actividad_no_replace BEFORE INSERT ON registro_actividad
WHEN EXISTS (SELECT 1 FROM registro_actividad WHERE id = new.id)
BEGIN SELECT RAISE(ABORT, 'El registro ya existe'); END;

-- RQ-35, RQ-36: history of backups.
CREATE TABLE backups (
    id               INTEGER PRIMARY KEY,
    tipo             TEXT NOT NULL CHECK (tipo IN ('manual', 'automatico')),
    alcance          TEXT NOT NULL DEFAULT 'bd_y_documentos'
                         CHECK (alcance IN ('solo_bd', 'bd_y_documentos')),
    destino          TEXT NOT NULL,
    ruta_archivo     TEXT NOT NULL,
    cifrado          INTEGER NOT NULL DEFAULT 1 CHECK (cifrado = 1),
    verificacion     TEXT NOT NULL DEFAULT 'pendiente'
                         CHECK (verificacion IN ('pendiente', 'correcta', 'fallida')),
    tamano_bytes     INTEGER,
    hash_integridad  TEXT,
    version_app      TEXT,
    version_esquema  INTEGER,
    estado           TEXT NOT NULL DEFAULT 'completado'
                         CHECK (estado IN ('completado', 'fallido')),
    fecha            TEXT NOT NULL DEFAULT (datetime('now'))
);

PRAGMA user_version = 3;
