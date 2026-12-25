package app.sayab.clinic;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * History of a patient (RQ-08, RQ-15 to RQ-19). Rows are added; they are replaced by a new one
 * or withdrawn with a reason, never changed.
 */
public final class History {

    public enum Category {
        FAMILY("heredofamiliar"), PATHOLOGICAL("patologico"), NON_PATHOLOGICAL("no_patologico");

        private final String code;

        Category(String code) {
            this.code = code;
        }
    }

    /** Which types go with which category is enforced by the schema. */
    public enum Kind {
        CHRONIC("cronica"), SURGICAL("quirurgico"), HOSPITALIZATION("hospitalizacion"),
        TRAUMA("traumatismo"), TRANSFUSION("transfusion"), TOBACCO("tabaco"),
        ALCOHOL("alcohol"), OTHER_SUBSTANCES("otras_sustancias"), DIET("alimentacion"),
        RELIGION("religion"), IMMUNIZATIONS("inmunizaciones"), OTHER("otro");

        private final String code;

        Kind(String code) {
            this.code = code;
        }
    }

    public enum Severity { LEVE, MODERADA, GRAVE, DESCONOCIDA }

    public enum ScreeningType { PAP, MASTOGRAFIA }

    /** {@code kind} is null and {@code relative} required for family history only. */
    public record Antecedent(Category category, Kind kind, String relative, String description,
            LocalDate date) {

        @Override
        public String toString() {
            return "Antecedent";
        }
    }

    public record Allergy(String substance, String reaction, Severity severity) {

        @Override
        public String toString() {
            return "Allergy";
        }
    }

    public record Screening(ScreeningType type, LocalDate date, String result) {

        @Override
        public String toString() {
            return "Screening";
        }
    }

    /** Gynaecological and obstetric data; no field is mandatory (RQ-17). */
    public record Gynecology(Integer menarcheAge, String cycles, LocalDate lastPeriod,
            Integer sexualDebutAge, Integer pregnancies, Integer deliveries, Integer cesareans,
            Integer abortions, String familyPlanning, Integer sexualPartners, String stis) {

        @Override
        public String toString() {
            return "Gynecology";
        }
    }

    /** A stored row. The times are UTC; the last two are null while it is not withdrawn. */
    public record Entry<T>(long id, T value, Long replacesId, LocalDateTime createdAt,
            LocalDateTime withdrawnAt, String withdrawalReason) {

        @Override
        public String toString() {
            return "Entry[id=" + id + "]";
        }
    }

    public record Snapshot(long id, Gynecology value, LocalDateTime createdAt) {

        @Override
        public String toString() {
            return "Snapshot[id=" + id + "]";
        }
    }

    /** One of the three tables with replacement and withdrawal. */
    public final class Register<T> {

        private final String table;
        private final String columns;
        private final Store.Row<T> reader;
        private final java.util.function.Function<T, Object[]> writer;

        private Register(String table, String columns, Store.Row<T> reader,
                java.util.function.Function<T, Object[]> writer) {
            this.table = table;
            this.columns = columns;
            this.reader = reader;
            this.writer = writer;
        }

        public long add(long patientId, T value) {
            return store.transaction(() -> insert(patientId, value, null));
        }

        /** Adds the new version of a row in force; the former one is kept. */
        public long replace(long id, T value) {
            return store.transaction(() -> insert(requireInForce(id), value, id));
        }

        public void withdraw(long id, String reason) {
            if (reason == null || reason.isBlank()) {
                throw new ClinicException.MissingData("Falta el motivo del retiro.");
            }
            store.transaction(() -> {
                requireInForce(id);
                return store.update("UPDATE " + table + " SET retirado_en = ?,"
                        + " motivo_retiro = ? WHERE id = ?", store.now(), reason.strip(), id);
            });
        }

        /** Neither withdrawn nor replaced. */
        public List<Entry<T>> inForce(long patientId) {
            return entries(table + "_vigentes", patientId);
        }

        /** Every row ever recorded. */
        public List<Entry<T>> all(long patientId) {
            return entries(table, patientId);
        }

        private List<Entry<T>> entries(String source, long patientId) {
            return store.read(() -> store.list("SELECT * FROM " + source
                    + " WHERE paciente_id = ? ORDER BY id", this::entry, patientId));
        }

        private Entry<T> entry(ResultSet result) throws SQLException {
            long replaced = result.getLong("reemplaza_id");
            Long replacesId = result.wasNull() ? null : replaced;
            return new Entry<>(result.getLong("id"), reader.read(result), replacesId,
                    Store.stamp(result.getString("creado_en")),
                    Store.stamp(result.getString("retirado_en")),
                    result.getString("motivo_retiro"));
        }

        private long requireInForce(long id) throws SQLException {
            return store.optional("SELECT paciente_id FROM " + table + "_vigentes WHERE id = ?",
                    r -> r.getLong(1), id).orElseThrow(() -> new ClinicException.NotAllowed(
                            "El registro no existe o ya no está vigente."));
        }

        private long insert(long patientId, T value, Long replacesId) throws SQLException {
            Object[] fields = writer.apply(value);
            Object[] values = new Object[fields.length + 3];
            System.arraycopy(fields, 0, values, 0, fields.length);
            values[fields.length] = patientId;
            values[fields.length + 1] = replacesId;
            values[fields.length + 2] = store.now();
            return store.insert("INSERT INTO " + table + " (" + columns + ", paciente_id,"
                    + " reemplaza_id, creado_en) VALUES ("
                    + "?, ".repeat(values.length - 1) + "?)", values);
        }
    }

    private final Store store;

    History(Store store) {
        this.store = store;
    }

    public Register<Antecedent> antecedents() {
        return new Register<>("antecedentes",
                "categoria, tipo, parentesco, descripcion, fecha",
                r -> new Antecedent(category(r.getString("categoria")),
                        kind(r.getString("tipo")), r.getString("parentesco"),
                        r.getString("descripcion"), date(r.getString("fecha"))),
                a -> new Object[] {a.category() == null ? null : a.category().code,
                    a.kind() == null ? null : a.kind().code, a.relative(), a.description(),
                    a.date()});
    }

    public Register<Allergy> allergies() {
        return new Register<>("alergias", "sustancia, reaccion, severidad",
                r -> {
                    String severity = r.getString("severidad");
                    return new Allergy(r.getString("sustancia"), r.getString("reaccion"),
                            severity == null ? null
                                    : Severity.valueOf(severity.toUpperCase(Locale.ROOT)));
                },
                a -> new Object[] {a.substance(), a.reaction(), a.severity() == null ? null
                        : a.severity().name().toLowerCase(Locale.ROOT)});
    }

    public Register<Screening> screenings() {
        return new Register<>("tamizajes", "tipo, fecha, resultado",
                r -> new Screening(
                        ScreeningType.valueOf(r.getString("tipo").toUpperCase(Locale.ROOT)),
                        date(r.getString("fecha")), r.getString("resultado")),
                s -> new Object[] {s.type() == null ? null
                        : s.type().name().toLowerCase(Locale.ROOT), s.date(), s.result()});
    }

    /** Saves a new version of the gynaecological and obstetric data. */
    public long saveGynecology(long patientId, Gynecology g) {
        return store.transaction(() -> store.insert("INSERT INTO gineco_obstetricos ("
                + "paciente_id, menarca_edad, ciclos, fur, ivsa_edad, gestas, partos,"
                + " cesareas, abortos, metodo_planificacion, parejas_sexuales, its, creado_en)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                patientId, g.menarcheAge(), g.cycles(), g.lastPeriod(), g.sexualDebutAge(),
                g.pregnancies(), g.deliveries(), g.cesareans(), g.abortions(),
                g.familyPlanning(), g.sexualPartners(), g.stis(), store.now()));
    }

    /** The latest version, which is the one in force. */
    public Optional<Snapshot> currentGynecology(long patientId) {
        List<Snapshot> history = gynecologyHistory(patientId);
        return history.isEmpty() ? Optional.empty() : Optional.of(history.getLast());
    }

    public List<Snapshot> gynecologyHistory(long patientId) {
        return store.read(() -> store.list("SELECT * FROM gineco_obstetricos"
                + " WHERE paciente_id = ? ORDER BY id",
                r -> new Snapshot(r.getLong("id"), new Gynecology(integer(r, "menarca_edad"),
                        r.getString("ciclos"), date(r.getString("fur")),
                        integer(r, "ivsa_edad"), integer(r, "gestas"), integer(r, "partos"),
                        integer(r, "cesareas"), integer(r, "abortos"),
                        r.getString("metodo_planificacion"), integer(r, "parejas_sexuales"),
                        r.getString("its")), Store.stamp(r.getString("creado_en"))),
                patientId));
    }

    private static Integer integer(ResultSet result, String column) throws SQLException {
        int value = result.getInt(column);
        return result.wasNull() ? null : value;
    }

    private static LocalDate date(String value) {
        return value == null ? null : LocalDate.parse(value);
    }

    private static Category category(String code) {
        for (Category category : Category.values()) {
            if (category.code.equals(code)) {
                return category;
            }
        }
        return null;
    }

    private static Kind kind(String code) {
        for (Kind kind : Kind.values()) {
            if (kind.code.equals(code)) {
                return kind;
            }
        }
        return null;
    }
}
