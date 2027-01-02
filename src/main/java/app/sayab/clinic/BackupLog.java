package app.sayab.clinic;

import app.sayab.db.Database;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** What the backups read and write in the database (RQ-35, RQ-36). */
public final class BackupLog {

    public enum Kind {
        MANUAL("manual"), AUTOMATIC("automatico");

        private final String code;

        Kind(String code) {
            this.code = code;
        }
    }

    public enum Destination {
        FOLDER("carpeta"), LOCAL("local");

        private final String code;

        Destination(String code) {
            this.code = code;
        }
    }

    /** A backup that was verified in the chosen folder, as its row tells it. */
    public record Recorded(String fileName, long size, Instant date,
            boolean withDocuments) {
    }

    // An incomplete backup was verified too: it holds all that there was to copy.
    private static final String VERIFIED = "('correcta', 'incompleta')";
    // Since version 3 a backup holds no documents; those before keep the default of the column.
    private static final String WITHOUT_DOCUMENTS = "solo_bd";

    private final Store store;

    BackupLog(Store store) {
        this.store = store;
    }

    /** Runs work on the database file while it is closed, and opens it again. */
    public void whileClosed(byte[] key, Database.FileWork work) throws IOException {
        store.whileClosed(key, work);
    }

    /** The folder chosen by the doctor. */
    public Optional<String> folder() {
        return store.read(() -> store.optional("SELECT coalesce(carpeta_respaldo, '')"
                + " FROM configuracion", r -> r.getString(1))
                .filter(folder -> !folder.isEmpty()));
    }

    public void setFolder(String folder) {
        store.transaction(() -> store.update(
                "UPDATE configuracion SET carpeta_respaldo = ?", folder));
    }

    /**
     * The backups that reached the chosen folder. Only the name of each file is given: the
     * folder may since have moved, or the data may come from another computer.
     */
    public List<Recorded> inFolder() {
        return store.read(() -> store.list("SELECT ruta_archivo, tamano_bytes, fecha,"
                + " alcance FROM backups WHERE destino = ? AND verificacion IN " + VERIFIED,
                r -> {
                    String path = r.getString(1);
                    int separator = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
                    return new Recorded(path.substring(separator + 1), r.getLong(2),
                            Store.stamp(r.getString(3)), !WITHOUT_DOCUMENTS.equals(r.getString(4)));
                }, Destination.FOLDER.code));
    }

    /**
     * A verified backup at its destination. It is not {@code complete} if the file of some
     * document was missing (D-036).
     */
    public void succeeded(Kind kind, Destination destination, String path, long size,
            String hash, boolean complete) {
        store.transaction(() -> store.update("INSERT INTO backups (tipo, destino, ruta_archivo,"
                + " verificacion, estado, tamano_bytes, hash_integridad, version_esquema, fecha,"
                + " alcance) VALUES (?, ?, ?, ?, 'completado', ?, ?, ?, ?, ?)",
                kind.code, destination.code, path, complete ? "correcta" : "incompleta", size,
                hash, Database.SCHEMA_VERSION,
                store.now(), WITHOUT_DOCUMENTS));
    }

    /** Whether the latest backup that reached the chosen folder was left incomplete. */
    public boolean lastIncomplete() {
        return store.read(() -> store.optional("SELECT verificacion FROM backups"
                + " WHERE destino = ? AND verificacion IN " + VERIFIED + " ORDER BY id DESC"
                + " LIMIT 1", r -> r.getString(1), Destination.FOLDER.code)
                .map("incompleta"::equals).orElse(false));
    }

    /** A backup that did not reach its destination. */
    public void failed(Kind kind, Destination destination, String path) {
        store.transaction(() -> store.update("INSERT INTO backups (tipo, destino, ruta_archivo,"
                + " verificacion, estado, version_esquema, fecha)"
                + " VALUES (?, ?, ?, 'fallida', 'fallido', ?, ?)",
                kind.code, destination.code, path, Database.SCHEMA_VERSION, store.now()));
    }

    /** One row of the audit log for a backup, whatever the number of destinations. */
    public void created() {
        log("crear_respaldo", null);
    }

    /**
     * Removes a backup file for the retention. It runs inside the transaction of the audit row:
     * if the removal fails, the row is not kept.
     */
    public void delete(String path, Runnable removal) {
        store.transaction(() -> {
            Long id = store.optional("SELECT id FROM backups WHERE ruta_archivo = ?"
                    + " AND estado = 'completado' ORDER BY id DESC", r -> r.getLong(1), path)
                    .orElse(null);
            store.auditRecord("eliminar_respaldo", "respaldo", id);
            removal.run();
            return null;
        });
    }

    /** Written in the restored database. */
    public void restored() {
        log("restaurar_respaldo", null);
    }

    /** When the latest verified backup was made, at that destination or at any if null. */
    public Optional<Instant> lastVerified(Destination destination) {
        String code = destination == null ? null : destination.code;
        return date("SELECT coalesce(max(fecha), '') FROM backups"
                + " WHERE verificacion IN " + VERIFIED + " AND (? IS NULL OR destino = ?)",
                code, code);
    }

    /** When the doctor first got in, to count from if there is no backup yet. */
    public Optional<Instant> firstAccess() {
        return date("SELECT coalesce(min(fecha), '') FROM registro_actividad"
                + " WHERE accion = 'acceso'");
    }

    private Optional<Instant> date(String sql, Object... values) {
        return store.read(() -> store.optional(sql, r -> r.getString(1), values)
                .filter(date -> !date.isEmpty()).map(Store::stamp));
    }

    private void log(String action, Long id) {
        store.transaction(() -> {
            store.auditRecord(action, "respaldo", id);
            return null;
        });
    }
}
