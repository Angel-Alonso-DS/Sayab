package app.sayab.clinic;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The rows of the documents and their audit (RQ-26, RQ-28). */
public final class DocumentLog {

    private static final String SELECT = "SELECT id, paciente_id, nota_id, aclaratoria_id,"
            + " nombre_archivo, ruta_archivo, tamano_bytes, hash_integridad, mime_type,"
            + " fecha_subida, retirado_en, motivo_retiro FROM documentos";

    /**
     * A stored document. {@code name} is the original one and {@code fileName} that of the
     * encrypted file.
     */
    public record Entry(long id, long patientId, Long noteId, Long addendumId, String name,
            String fileName, long size, String hash, String mimeType, Instant attachedAt,
            Instant withdrawnAt, String withdrawalReason) {

        // Names and reasons must not reach a log by accident.
        @Override
        public String toString() {
            return "Document " + id;
        }
    }

    /** What is stored about a file that has just been encrypted. */
    public record NewDocument(long patientId, Long noteId, Long addendumId, String name,
            String fileName, long size, String hash, String mimeType) {

        @Override
        public String toString() {
            return "New document";
        }
    }

    private final Store store;

    DocumentLog(Store store) {
        this.store = store;
    }

    /** The database only links to a draft of the same patient. */
    public long add(NewDocument document) {
        return store.transaction(() -> {
            long id = store.insert("INSERT INTO documentos (paciente_id, nota_id,"
                    + " aclaratoria_id, nombre_archivo, ruta_archivo, tamano_bytes,"
                    + " hash_integridad, mime_type, fecha_subida)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    document.patientId(), document.noteId(), document.addendumId(),
                    document.name(), document.fileName(), document.size(), document.hash(),
                    document.mimeType(), store.now());
            store.audit("adjuntar_documento", "documento", id);
            return id;
        });
    }

    public Entry find(long id) {
        return store.read(() -> store.one(SELECT + " WHERE id = ?", DocumentLog::entry, id));
    }

    /** The documents of a patient, the oldest first. */
    public List<Entry> list(long patientId, boolean includeWithdrawn) {
        return store.read(() -> store.list(SELECT + " WHERE paciente_id = ?"
                + " AND (? OR retirado_en IS NULL) ORDER BY id", DocumentLog::entry,
                patientId, includeWithdrawn ? 1 : 0));
    }

    /** The file stays; only the row says it was withdrawn. */
    public void withdraw(long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ClinicException.MissingData("Falta el motivo del retiro.");
        }
        store.transaction(() -> {
            if (find(id).withdrawnAt() != null) {
                throw new ClinicException.NotAllowed("El documento ya está retirado.");
            }
            store.update("UPDATE documentos SET retirado_en = ?, motivo_retiro = ?"
                    + " WHERE id = ?", store.now(), reason.strip(), id);
            store.audit("retirar_documento", "documento", id);
            return null;
        });
    }

    /** The file names of every row, withdrawn ones included. */
    public Set<String> fileNames() {
        return store.read(() -> new HashSet<>(
                store.list("SELECT ruta_archivo FROM documentos", r -> r.getString(1))));
    }

    /** What the file of a document must be. */
    public record Expected(long id, String fileName, long size, String hash) {

        @Override
        public String toString() {
            return "Document " + id;
        }
    }

    /** Every document, withdrawn ones included, with the size and hash of its plaintext. */
    public List<Expected> expected() {
        return store.read(() -> store.list("SELECT id, ruta_archivo,"
                + " coalesce(tamano_bytes, 0), coalesce(hash_integridad, '') FROM documentos"
                + " ORDER BY id",
                r -> new Expected(r.getLong(1), r.getString(2), r.getLong(3), r.getString(4))));
    }

    private static Entry entry(ResultSet r) throws SQLException {
        return new Entry(r.getLong("id"), r.getLong("paciente_id"), nullable(r, "nota_id"),
                nullable(r, "aclaratoria_id"), r.getString("nombre_archivo"),
                r.getString("ruta_archivo"), r.getLong("tamano_bytes"),
                r.getString("hash_integridad"), r.getString("mime_type"),
                Store.stamp(r.getString("fecha_subida")),
                Store.stamp(r.getString("retirado_en")), r.getString("motivo_retiro"));
    }

    private static Long nullable(ResultSet r, String column) throws SQLException {
        long value = r.getLong(column);
        return r.wasNull() ? null : value;
    }
}
