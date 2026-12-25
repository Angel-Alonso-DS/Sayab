package app.sayab.clinic;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.List;

/**
 * Closing hash of notes and addenda, format {@code v1} (RQ-10): {@code "v1:"} and the SHA-256 in
 * hexadecimal of a sequence of values. Each value is one type byte (0 null, 1 integer, 2 real,
 * 3 text), its length in 4 bytes and its bytes: integers as 8 bytes, reals as the 8 bytes of
 * {@link Double#doubleToLongBits}, texts in UTF-8. All numbers are big-endian. Values are hashed
 * as stored, without normalizing.
 *
 * <p>Changing anything here breaks the verification of every closed note: a new format needs a
 * new prefix.
 */
final class NoteHash {

    /** Who closes and when. */
    record Signature(String closedAt, long signerId, String name, String licence) {
    }

    private static final String NOTE_TAG = "sayab-note-v1";
    private static final String ADDENDUM_TAG = "sayab-addendum-v1";

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

    private NoteHash() {
    }

    static String ofNote(Store store, long id, Signature signature) throws SQLException {
        NoteHash hash = new NoteHash();
        hash.add(NOTE_TAG);
        hash.addRow(store, "SELECT id, paciente_id, cita_id, tipo, creado_en, motivo,"
                + " padecimiento_actual, interrogatorio_aparatos, evolucion, exploracion_fisica,"
                + " resultados_estudios, diagnostico, tratamiento, plan, pronostico"
                + " FROM notas WHERE id = ?", id);
        // Seven nulls if the note has no vital signs.
        hash.addRow(store, "SELECT s.presion_arterial, s.frecuencia_cardiaca,"
                + " s.frecuencia_respiratoria, s.temperatura_c, s.saturacion_oxigeno,"
                + " s.peso_kg, s.talla_cm FROM notas n"
                + " LEFT JOIN signos_vitales s ON s.nota_id = n.id WHERE n.id = ?", id);
        hash.add(signature);
        hash.addDocuments(store, "nota_id", id);
        return hash.result();
    }

    static String ofAddendum(Store store, long id, Signature signature) throws SQLException {
        NoteHash hash = new NoteHash();
        hash.add(ADDENDUM_TAG);
        hash.addRow(store, "SELECT id, nota_id, creado_en, contenido FROM notas_aclaratorias"
                + " WHERE id = ?", id);
        hash.add(signature);
        hash.addDocuments(store, "aclaratoria_id", id);
        return hash.result();
    }

    private void add(Signature signature) {
        add(signature.closedAt());
        add(signature.signerId());
        add(signature.name());
        add(signature.licence());
    }

    private void addRow(Store store, String sql, long id) throws SQLException {
        store.one(sql, result -> {
            addColumns(result);
            return true;
        }, id);
    }

    private void addColumns(ResultSet result) throws SQLException {
        for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
            add(result.getObject(i));
        }
    }

    /** The number of linked documents and, by ascending id, their id and file hash. */
    private void addDocuments(Store store, String column, long id) throws SQLException {
        // Withdrawn documents stay in: withdrawing one does not alter what was signed (D-026).
        List<Object[]> documents = store.list("SELECT id, hash_integridad FROM documentos"
                + " WHERE " + column + " = ? ORDER BY id",
                r -> new Object[] {r.getObject(1), r.getObject(2)}, id);
        add((long) documents.size());
        for (Object[] document : documents) {
            add(document[0]);
            add(document[1]);
        }
    }

    private void add(Object value) {
        switch (value) {
            case null -> write(0, new byte[0]);
            case Integer number -> write(1, eight(number.longValue()));
            case Long number -> write(1, eight(number));
            case Double number -> write(2, eight(Double.doubleToLongBits(number)));
            case String text -> write(3, text.getBytes(StandardCharsets.UTF_8));
            default -> throw new IllegalStateException("Unexpected column type");
        }
    }

    private static byte[] eight(long value) {
        return ByteBuffer.allocate(Long.BYTES).putLong(value).array();
    }

    private void write(int type, byte[] content) {
        bytes.write(type);
        bytes.writeBytes(ByteBuffer.allocate(Integer.BYTES).putInt(content.length).array());
        bytes.writeBytes(content);
    }

    private String result() {
        try {
            return "v1:" + HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
