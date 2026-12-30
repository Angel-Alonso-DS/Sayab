package app.sayab.clinic;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Notes and their addenda (RQ-09 to RQ-14, RQ-24, RQ-43). Record timestamps are UTC. */
public final class Notes {

    public enum Type {
        FIRST("primera"), SUBSEQUENT("subsecuente");

        private final String code;

        Type(String code) {
            this.code = code;
        }
    }

    public enum State {
        DRAFT("borrador"), CLOSED("cerrada"), DISCARDED("descartada");

        private final String code;

        State(String code) {
            this.code = code;
        }

        static State of(String code) {
            for (State state : values()) {
                if (state.code.equals(code)) {
                    return state;
                }
            }
            throw new IllegalStateException("Unknown state");
        }
    }

    /**
     * The sections of a note. {@code currentCondition} and {@code systemsReview} belong to the
     * first note only. Texts are stored as given; an empty one is absent.
     */
    public record Content(String reason, String currentCondition, String systemsReview,
            String evolution, String physicalExam, String studyResults, String diagnosis,
            String treatment, String plan, String prognosis) {

        public Content {
            reason = absent(reason);
            currentCondition = absent(currentCondition);
            systemsReview = absent(systemsReview);
            evolution = absent(evolution);
            physicalExam = absent(physicalExam);
            studyResults = absent(studyResults);
            diagnosis = absent(diagnosis);
            treatment = absent(treatment);
            plan = absent(plan);
            prognosis = absent(prognosis);
        }

        @Override
        public String toString() {
            return "Content";
        }
    }

    /** Vital signs; all optional. */
    public record Vitals(String bloodPressure, Integer heartRate, Integer respiratoryRate,
            Double temperature, Integer oxygenSaturation, Double weightKg, Double heightCm) {

        /** Weight in kg over height in m squared, with one decimal (RQ-14). */
        public Optional<BigDecimal> bmi() {
            if (weightKg == null || heightCm == null || heightCm <= 0 || weightKg <= 0) {
                return Optional.empty();
            }
            BigDecimal metres = BigDecimal.valueOf(heightCm).movePointLeft(2);
            return Optional.of(BigDecimal.valueOf(weightKg)
                    .divide(metres.multiply(metres), 1, RoundingMode.HALF_UP));
        }

        @Override
        public String toString() {
            return "Vitals";
        }
    }

    /** A stored note. {@code vitals} is null if none were recorded. */
    public record Note(long id, long patientId, Long appointmentId, Type type, State state,
            Content content, Vitals vitals, LocalDateTime createdAt, LocalDateTime closedAt,
            String signerName, String signerLicence, String hash, LocalDateTime discardedAt,
            LocalDateTime annulledAt, String annulmentReason) {

        @Override
        public String toString() {
            return "Note[id=" + id + "]";
        }
    }

    /** A stored addendum of a closed note. */
    public record Addendum(long id, long noteId, State state, String content,
            LocalDateTime createdAt, LocalDateTime closedAt, String signerName,
            String signerLicence, String hash, LocalDateTime discardedAt) {

        @Override
        public String toString() {
            return "Addendum[id=" + id + "]";
        }
    }

    public enum Kind { NOTE, ADDENDUM }

    /** A draft waiting to be closed (RQ-11). {@code noteId} is that of the note it belongs to. */
    public record Pending(Kind kind, long id, long noteId, long patientId,
            LocalDateTime createdAt) {
    }

    private final Store store;
    private final Patients patients;

    Notes(Store store, Patients patients) {
        this.store = store;
        this.patients = patients;
    }

    /**
     * Opens a draft. It is the first note if the patient has none in force, and a subsequent one
     * otherwise.
     */
    public long start(long patientId) {
        return store.transaction(() -> {
            patients.requireNotArchived(patientId);
            return insert(patientId, null);
        });
    }

    /** Opens a draft for an appointment and marks it as done, or neither (RQ-24). */
    public long startFromAppointment(long appointmentId) {
        return store.transaction(() -> {
            record Source(long patientId, String status, boolean taken) {
            }
            Source source = store.one("SELECT paciente_id, estado, EXISTS (SELECT 1 FROM notas"
                    + " WHERE cita_id = citas.id AND estado <> 'descartada'"
                    + " AND anulada_en IS NULL) FROM citas WHERE id = ?",
                    r -> new Source(r.getLong(1), r.getString(2), r.getBoolean(3)),
                    appointmentId);
            patients.requireNotArchived(source.patientId());
            if (source.taken()) {
                throw new ClinicException.NotAllowed("La cita ya tiene una nota.");
            }
            if (source.status().equals("pendiente")) {
                store.update("UPDATE citas SET estado = 'realizada' WHERE id = ?",
                        appointmentId);
            } else if (!source.status().equals("realizada")) {
                throw new ClinicException.NotAllowed(
                        "La cita no admite notas: está cancelada o no se presentó.");
            }
            return insert(source.patientId(), appointmentId);
        });
    }

    private long insert(long patientId, Long appointmentId) throws SQLException {
        boolean hasFirst = store.optional("SELECT 1 FROM notas WHERE paciente_id = ?"
                + " AND tipo = 'primera' AND estado <> 'descartada' AND anulada_en IS NULL",
                r -> true, patientId).isPresent();
        return store.insert("INSERT INTO notas (paciente_id, tipo, cita_id, creado_en)"
                + " VALUES (?, ?, ?, ?)",
                patientId, (hasFirst ? Type.SUBSEQUENT : Type.FIRST).code, appointmentId,
                store.now());
    }

    public void saveDraft(long id, Content content) {
        store.transaction(() -> {
            Note note = requireDraft(id);
            if (note.type() != Type.FIRST
                    && (content.currentCondition() != null || content.systemsReview() != null)) {
                throw new ClinicException.NotAllowed("Solo la primera nota tiene padecimiento"
                        + " actual e interrogatorio por aparatos.");
            }
            return store.update("UPDATE notas SET motivo = ?, padecimiento_actual = ?,"
                    + " interrogatorio_aparatos = ?, evolucion = ?, exploracion_fisica = ?,"
                    + " resultados_estudios = ?, diagnostico = ?, tratamiento = ?, plan = ?,"
                    + " pronostico = ? WHERE id = ?",
                    content.reason(), content.currentCondition(), content.systemsReview(),
                    content.evolution(), content.physicalExam(), content.studyResults(),
                    content.diagnosis(), content.treatment(), content.plan(),
                    content.prognosis(), id);
        });
    }

    public void saveVitals(long id, Vitals vitals) {
        requireFinite(vitals.temperature());
        requireFinite(vitals.weightKg());
        requireFinite(vitals.heightCm());
        store.transaction(() -> {
            requireDraft(id);
            Object[] values = {absent(vitals.bloodPressure()), vitals.heartRate(),
                vitals.respiratoryRate(), vitals.temperature(), vitals.oxygenSaturation(),
                vitals.weightKg(), vitals.heightCm(), id};
            // No upsert: the schema rejects it.
            int updated = store.update("UPDATE signos_vitales SET presion_arterial = ?,"
                    + " frecuencia_cardiaca = ?, frecuencia_respiratoria = ?, temperatura_c = ?,"
                    + " saturacion_oxigeno = ?, peso_kg = ?, talla_cm = ? WHERE nota_id = ?",
                    values);
            if (updated == 0) {
                store.update("INSERT INTO signos_vitales (presion_arterial,"
                        + " frecuencia_cardiaca, frecuencia_respiratoria, temperatura_c,"
                        + " saturacion_oxigeno, peso_kg, talla_cm, nota_id)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)", values);
            }
            return null;
        });
    }

    /** Signs and freezes a draft (RQ-10, RQ-12). */
    public void close(long id) {
        store.transaction(() -> {
            requireDraft(id);
            NoteHash.Signature signature = signature();
            store.update("UPDATE notas SET estado = 'cerrada', cerrada_en = ?, firmada_por = ?,"
                    + " firmante_nombre = ?, firmante_cedula = ?, hash_contenido = ?"
                    + " WHERE id = ?",
                    signature.closedAt(), signature.signerId(), signature.name(),
                    signature.licence(), NoteHash.ofNote(store, id, signature), id);
            store.audit("cerrar_nota", "nota", id);
            return null;
        });
    }

    /** Discards a draft; its content is kept (D-025). */
    public void discard(long id) {
        store.transaction(() -> {
            requireDraft(id);
            store.update("UPDATE notas SET estado = 'descartada', descartada_en = ?"
                    + " WHERE id = ?", store.now(), id);
            store.audit("descartar_nota", "nota", id);
            return null;
        });
    }

    /** Annuls a closed note, which stays visible and unchanged (RQ-13). */
    public void annul(long id, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ClinicException.MissingData("Falta el motivo de la anulación.");
        }
        store.transaction(() -> {
            Note note = find(id);
            if (note.state() != State.CLOSED || note.annulledAt() != null) {
                throw new ClinicException.NotAllowed(
                        "Solo se anula una nota cerrada que no esté anulada.");
            }
            store.update("UPDATE notas SET anulada_en = ?, motivo_anulacion = ? WHERE id = ?",
                    store.now(), reason.strip(), id);
            store.audit("anular_nota", "nota", id);
            return null;
        });
    }

    /** Whether a closed note still matches the hash taken when it was closed. */
    public boolean verify(long id) {
        return store.read(() -> verify("notas", id,
                signature -> NoteHash.ofNote(store, id, signature)));
    }

    public Note find(long id) {
        return store.read(() -> store.one(SELECT_NOTE + " WHERE n.id = ?", this::note, id));
    }

    /** The notes of a patient in chronological order, without the discarded ones (RQ-07). */
    public List<Note> ofPatient(long patientId) {
        return store.read(() -> store.list(SELECT_NOTE + " WHERE n.paciente_id = ?"
                + " AND n.estado <> 'descartada' ORDER BY n.creado_en, n.id",
                this::note, patientId));
    }

    /** Every draft of note or addendum, oldest first (RQ-11). */
    public List<Pending> pendingToClose() {
        return store.read(() -> store.list("SELECT 'NOTE', id, id, paciente_id, creado_en"
                + " FROM notas WHERE estado = 'borrador' UNION ALL"
                + " SELECT 'ADDENDUM', a.id, a.nota_id, n.paciente_id, a.creado_en"
                + " FROM notas_aclaratorias a JOIN notas n ON n.id = a.nota_id"
                + " WHERE a.estado = 'borrador' ORDER BY 5, 1 DESC, 2",
                r -> new Pending(Kind.valueOf(r.getString(1)), r.getLong(2), r.getLong(3),
                        r.getLong(4), Store.stamp(r.getString(5)))));
    }

    /** Allowed for archived patients too: it corrects the record, it is not new care (D-028). */
    public long createAddendum(long noteId) {
        return store.transaction(() -> {
            Note note = find(noteId);
            if (note.state() != State.CLOSED || note.annulledAt() != null) {
                throw new ClinicException.NotAllowed(
                        "Solo se aclara una nota cerrada que no esté anulada.");
            }
            return store.insert("INSERT INTO notas_aclaratorias (nota_id, creado_en)"
                    + " VALUES (?, ?)", noteId, store.now());
        });
    }

    public void saveAddendum(long id, String content) {
        store.transaction(() -> {
            requireDraftAddendum(id);
            return store.update("UPDATE notas_aclaratorias SET contenido = ? WHERE id = ?",
                    absent(content), id);
        });
    }

    public void closeAddendum(long id) {
        store.transaction(() -> {
            requireDraftAddendum(id);
            NoteHash.Signature signature = signature();
            store.update("UPDATE notas_aclaratorias SET estado = 'cerrada', cerrada_en = ?,"
                    + " firmada_por = ?, firmante_nombre = ?, firmante_cedula = ?,"
                    + " hash_contenido = ? WHERE id = ?",
                    signature.closedAt(), signature.signerId(), signature.name(),
                    signature.licence(), NoteHash.ofAddendum(store, id, signature), id);
            store.audit("cerrar_aclaratoria", "aclaratoria", id);
            return null;
        });
    }

    public void discardAddendum(long id) {
        store.transaction(() -> {
            requireDraftAddendum(id);
            store.update("UPDATE notas_aclaratorias SET estado = 'descartada',"
                    + " descartada_en = ? WHERE id = ?", store.now(), id);
            store.audit("descartar_aclaratoria", "aclaratoria", id);
            return null;
        });
    }

    public boolean verifyAddendum(long id) {
        return store.read(() -> verify("notas_aclaratorias", id,
                signature -> NoteHash.ofAddendum(store, id, signature)));
    }

    public Addendum findAddendum(long id) {
        return store.read(() -> store.one("SELECT * FROM notas_aclaratorias WHERE id = ?",
                Notes::addendum, id));
    }

    /** The addenda of a note, without the discarded ones. */
    public List<Addendum> addendaOf(long noteId) {
        return store.read(() -> store.list("SELECT * FROM notas_aclaratorias WHERE nota_id = ?"
                + " AND estado <> 'descartada' ORDER BY creado_en, id", Notes::addendum, noteId));
    }

    @FunctionalInterface
    private interface Hasher {
        String hash(NoteHash.Signature signature) throws SQLException;
    }

    private boolean verify(String table, long id, Hasher hasher) throws SQLException {
        record Stored(NoteHash.Signature signature, String hash) {
        }
        Stored stored = store.one("SELECT cerrada_en, firmada_por, firmante_nombre,"
                + " firmante_cedula, hash_contenido FROM " + table
                + " WHERE id = ? AND estado = 'cerrada'",
                r -> new Stored(new NoteHash.Signature(r.getString(1), r.getLong(2),
                        r.getString(3), r.getString(4)), r.getString(5)), id);
        return hasher.hash(stored.signature()).equals(stored.hash());
    }

    private NoteHash.Signature signature() throws SQLException {
        String closedAt = store.now();
        return store.optional("SELECT id, nombre, cedula_profesional FROM usuario",
                r -> new NoteHash.Signature(closedAt, r.getLong(1), r.getString(2),
                        r.getString(3)))
                .orElseThrow(ClinicException.ProfileRequired::new);
    }

    private Note requireDraft(long id) {
        Note note = find(id);
        if (note.state() != State.DRAFT) {
            throw new ClinicException.NotAllowed("La nota ya no es un borrador.");
        }
        return note;
    }

    private void requireDraftAddendum(long id) {
        if (findAddendum(id).state() != State.DRAFT) {
            throw new ClinicException.NotAllowed("La nota aclaratoria ya no es un borrador.");
        }
    }

    private static final String SELECT_NOTE = "SELECT n.*, s.nota_id AS signos,"
            + " s.presion_arterial, s.frecuencia_cardiaca, s.frecuencia_respiratoria,"
            + " s.temperatura_c, s.saturacion_oxigeno, s.peso_kg, s.talla_cm"
            + " FROM notas n LEFT JOIN signos_vitales s ON s.nota_id = n.id";

    private Note note(ResultSet r) throws SQLException {
        Content content = new Content(r.getString("motivo"),
                r.getString("padecimiento_actual"), r.getString("interrogatorio_aparatos"),
                r.getString("evolucion"), r.getString("exploracion_fisica"),
                r.getString("resultados_estudios"), r.getString("diagnostico"),
                r.getString("tratamiento"), r.getString("plan"), r.getString("pronostico"));
        Vitals vitals = r.getObject("signos") == null ? null
                : new Vitals(r.getString("presion_arterial"),
                        integer(r, "frecuencia_cardiaca"),
                        integer(r, "frecuencia_respiratoria"), real(r, "temperatura_c"),
                        integer(r, "saturacion_oxigeno"), real(r, "peso_kg"),
                        real(r, "talla_cm"));
        long appointment = r.getLong("cita_id");
        Long appointmentId = r.wasNull() ? null : appointment;
        return new Note(r.getLong("id"), r.getLong("paciente_id"), appointmentId,
                r.getString("tipo").equals(Type.FIRST.code) ? Type.FIRST : Type.SUBSEQUENT,
                State.of(r.getString("estado")), content, vitals,
                Store.stamp(r.getString("creado_en")), Store.stamp(r.getString("cerrada_en")),
                r.getString("firmante_nombre"), r.getString("firmante_cedula"),
                r.getString("hash_contenido"), Store.stamp(r.getString("descartada_en")),
                Store.stamp(r.getString("anulada_en")), r.getString("motivo_anulacion"));
    }

    private static Addendum addendum(ResultSet r) throws SQLException {
        return new Addendum(r.getLong("id"), r.getLong("nota_id"),
                State.of(r.getString("estado")), r.getString("contenido"),
                Store.stamp(r.getString("creado_en")), Store.stamp(r.getString("cerrada_en")),
                r.getString("firmante_nombre"), r.getString("firmante_cedula"),
                r.getString("hash_contenido"), Store.stamp(r.getString("descartada_en")));
    }

    private static Integer integer(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }

    private static Double real(ResultSet result, String column) throws SQLException {
        double value = result.getDouble(column);
        return result.wasNull() ? null : value;
    }

    // SQLite would store a NaN as NULL.
    private static void requireFinite(Double value) {
        if (value != null && !Double.isFinite(value)) {
            throw new ClinicException.MissingData("Un signo vital no es un número válido.");
        }
    }

    private static String absent(String text) {
        return text == null || text.isEmpty() ? null : text;
    }
}
