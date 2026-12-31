-- Schema v5 to v6 (P5, D-036): a backup made while the file of a document is missing is kept,
-- marked as incomplete. Database runs it after the former scripts, in one transaction that is
-- checked before committing.

-- SQLite cannot change a CHECK, so the table is rebuilt with the same rows and ids.
CREATE TABLE backups_v6 (
    id               INTEGER PRIMARY KEY,
    tipo             TEXT NOT NULL CHECK (tipo IN ('manual', 'automatico')),
    alcance          TEXT NOT NULL DEFAULT 'bd_y_documentos'
                         CHECK (alcance IN ('solo_bd', 'bd_y_documentos')),
    destino          TEXT NOT NULL,
    ruta_archivo     TEXT NOT NULL,
    cifrado          INTEGER NOT NULL DEFAULT 1 CHECK (cifrado = 1),
    verificacion     TEXT NOT NULL DEFAULT 'pendiente'
                         CHECK (verificacion IN
                             ('pendiente', 'correcta', 'fallida', 'incompleta')),
    tamano_bytes     INTEGER,
    hash_integridad  TEXT,
    version_app      TEXT,
    version_esquema  INTEGER,
    estado           TEXT NOT NULL DEFAULT 'completado'
                         CHECK (estado IN ('completado', 'fallido')),
    fecha            TEXT NOT NULL DEFAULT (datetime('now'))
);

INSERT INTO backups_v6 (id, tipo, alcance, destino, ruta_archivo, cifrado, verificacion,
    tamano_bytes, hash_integridad, version_app, version_esquema, estado, fecha)
SELECT id, tipo, alcance, destino, ruta_archivo, cifrado, verificacion,
    tamano_bytes, hash_integridad, version_app, version_esquema, estado, fecha FROM backups;

DROP TABLE backups;
ALTER TABLE backups_v6 RENAME TO backups;

PRAGMA user_version = 6;
