package app.sayab.clinic;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Patients (RQ-01 to RQ-06). */
public final class Patients {

    public enum Sex { M, F, O }

    public enum BloodGroup {
        O_POSITIVE("O+"), O_NEGATIVE("O-"), A_POSITIVE("A+"), A_NEGATIVE("A-"),
        B_POSITIVE("B+"), B_NEGATIVE("B-"), AB_POSITIVE("AB+"), AB_NEGATIVE("AB-"),
        UNKNOWN("desconocido");

        private final String code;

        BloodGroup(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        static BloodGroup of(String code) {
            for (BloodGroup group : values()) {
                if (group.code.equals(code)) {
                    return group;
                }
            }
            return null;
        }
    }

    public enum State {
        INCOMPLETE("incompleto"), ACTIVE("activo"), ARCHIVED("archivado");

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
            return null;
        }
    }

    /** Which patients a list shows. Those with incomplete data count as active. */
    public enum Filter { ACTIVE, ARCHIVED }

    /** The personal data. Blank texts are stored as absent. */
    public record Data(String givenNames, String paternalSurname, String maternalSurname,
            Sex sex, LocalDate birthDate, BloodGroup bloodGroup, String phone, String curp,
            String email, String address) {

        public Data {
            givenNames = clean(givenNames);
            paternalSurname = clean(paternalSurname);
            maternalSurname = clean(maternalSurname);
            phone = clean(phone);
            curp = clean(curp);
            email = clean(email);
            address = clean(address);
        }

        @Override
        public String toString() {
            return "Data";
        }
    }

    /**
     * A stored patient. {@code beforeArchiving} and {@code archivedAt} (UTC) are only set for
     * archived ones.
     */
    public record Patient(long id, Data data, State state, State beforeArchiving,
            Instant archivedAt) {

        @Override
        public String toString() {
            return "Patient[id=" + id + "]";
        }
    }

    /**
     * Result of saving. The other patients with the same name and phone are a warning (RQ-06):
     * the data were saved anyway.
     */
    public record Saved(long id, List<Long> possibleDuplicates) {
    }

    public record Page(List<Patient> patients, int total) {
    }

    public record Counts(int total, int active, int archived) {
    }

    private static final String SELECT = "SELECT p.*, CASE WHEN p.estado = 'archivado' THEN"
            + " (SELECT max(fecha) FROM registro_actividad WHERE accion = 'archivar_paciente'"
            + " AND entidad_id = p.id) END AS archivado_en FROM pacientes p";

    private final Store store;

    Patients(Store store) {
        this.store = store;
    }

    /** A patient with only name and phone, to schedule a first appointment (RQ-02). */
    public Saved createIncomplete(String name, String phone) {
        Data data = new Data(name, null, null, null, null, null, phone, null, null, null);
        requireMinimum(data);
        return insert(data, State.INCOMPLETE);
    }

    /** A patient with all the mandatory data (RQ-01). */
    public Saved create(Data data) {
        requireAll(data);
        return insert(data, State.ACTIVE);
    }

    private Saved insert(Data data, State state) {
        return store.transaction(() -> {
            long id = store.insert("INSERT INTO pacientes (nombre, apellido_paterno,"
                    + " apellido_materno, sexo, fecha_nacimiento, grupo_sanguineo, telefono,"
                    + " curp, correo, direccion, estado, creado_en)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    data.givenNames(), data.paternalSurname(), data.maternalSurname(),
                    data.sex() == null ? null : data.sex().name(), data.birthDate(),
                    data.bloodGroup() == null ? null : data.bloodGroup().code(), data.phone(),
                    data.curp(), data.email(), data.address(), state.code, store.now());
            store.audit("crear_paciente", "paciente", id);
            return new Saved(id, duplicates(id, data));
        });
    }

    /** Completes the registration of a patient with incomplete data. */
    public Saved complete(long id, Data data) {
        requireAll(data);
        return store.transaction(() -> {
            Patient current = find(id);
            if (current.state() != State.INCOMPLETE) {
                throw new ClinicException.NotAllowed("El alta ya está completa o archivada.");
            }
            write(current, data);
            store.update("UPDATE pacientes SET estado = 'activo' WHERE id = ?", id);
            store.audit("editar_paciente", "paciente", id, "estado");
            return new Saved(id, duplicates(id, data));
        });
    }

    /** Changes the personal data, logging each field that changed, not its value (RQ-03). */
    public Saved update(long id, Data data) {
        return store.transaction(() -> {
            Patient current = find(id);
            if (current.state() == State.ACTIVE || current.beforeArchiving() == State.ACTIVE) {
                requireAll(data);
            } else {
                requireMinimum(data);
            }
            write(current, data);
            return new Saved(id, duplicates(id, data));
        });
    }

    private void write(Patient current, Data data) throws SQLException {
        Data old = current.data();
        List<String> changed = new ArrayList<>();
        compare(changed, "nombre", old.givenNames(), data.givenNames());
        compare(changed, "apellido_paterno", old.paternalSurname(), data.paternalSurname());
        compare(changed, "apellido_materno", old.maternalSurname(), data.maternalSurname());
        compare(changed, "sexo", old.sex(), data.sex());
        compare(changed, "fecha_nacimiento", old.birthDate(), data.birthDate());
        compare(changed, "grupo_sanguineo", old.bloodGroup(), data.bloodGroup());
        compare(changed, "telefono", old.phone(), data.phone());
        compare(changed, "curp", old.curp(), data.curp());
        compare(changed, "correo", old.email(), data.email());
        compare(changed, "direccion", old.address(), data.address());
        if (changed.isEmpty()) {
            return;
        }
        store.update("UPDATE pacientes SET nombre = ?, apellido_paterno = ?,"
                + " apellido_materno = ?, sexo = ?, fecha_nacimiento = ?, grupo_sanguineo = ?,"
                + " telefono = ?, curp = ?, correo = ?, direccion = ?, actualizado_en = ?"
                + " WHERE id = ?",
                data.givenNames(), data.paternalSurname(), data.maternalSurname(),
                data.sex() == null ? null : data.sex().name(), data.birthDate(),
                data.bloodGroup() == null ? null : data.bloodGroup().code(), data.phone(),
                data.curp(), data.email(), data.address(), store.now(), current.id());
        for (String field : changed) {
            store.audit("editar_paciente", "paciente", current.id(), field);
        }
    }

    private static void compare(List<String> changed, String field, Object old, Object value) {
        if (!Objects.equals(old, value)) {
            changed.add(field);
        }
    }

    /**
     * The patients that are not archived with the latest activity first: their registration or
     * their last appointment that has taken place and was not cancelled.
     */
    public List<Patient> recent(int limit) {
        record Activity(long id, Instant last) {
        }
        return store.read(() -> {
            List<Activity> all = store.list("SELECT p.id, p.creado_en,"
                    + " (SELECT max(inicio) FROM citas c WHERE c.paciente_id = p.id"
                    + " AND c.estado <> 'cancelada' AND c.inicio <= ?) AS ultima"
                    + " FROM pacientes p WHERE p.estado <> 'archivado'",
                    r -> new Activity(r.getLong("id"), latest(
                            Store.stamp(r.getString("creado_en")),
                            store.local(r.getString("ultima")))),
                    store.localNow());
            List<Patient> recent = new ArrayList<>();
            for (Activity one : all.stream()
                    .sorted(Comparator.comparing(Activity::last)
                            .thenComparingLong(Activity::id).reversed())
                    .limit(limit)
                    .toList()) {
                recent.add(find(one.id()));
            }
            return recent;
        });
    }

    private static Instant latest(Instant registered, Instant visit) {
        return visit != null && visit.isAfter(registered) ? visit : registered;
    }

    /** Archives, cancelling every pending appointment if asked to (§5.2). */
    public void archive(long id, boolean cancelPendingAppointments) {
        store.transaction(() -> {
            if (find(id).state() == State.ARCHIVED) {
                throw new ClinicException.NotAllowed("El paciente ya está archivado.");
            }
            if (cancelPendingAppointments) {
                List<Long> pending = store.list("SELECT id FROM citas WHERE paciente_id = ?"
                        + " AND estado = 'pendiente' ORDER BY id", r -> r.getLong(1), id);
                for (long appointment : pending) {
                    store.update("UPDATE citas SET estado = 'cancelada' WHERE id = ?",
                            appointment);
                    store.audit("cancelar_cita", "cita", appointment);
                }
            }
            store.update("UPDATE pacientes SET estado = 'archivado', estado_previo = estado,"
                    + " actualizado_en = ? WHERE id = ?", store.now(), id);
            store.audit("archivar_paciente", "paciente", id);
            return null;
        });
    }

    /**
     * The patients with the same name and phone as these data, to warn before saving them
     * (RQ-06).
     */
    public List<Long> possibleDuplicates(Data data) {
        return store.read(() -> duplicates(0, data));
    }

    /** Returns the patient to the state it had before being archived (D-025). */
    public void unarchive(long id) {
        store.transaction(() -> {
            if (find(id).state() != State.ARCHIVED) {
                throw new ClinicException.NotAllowed("El paciente no está archivado.");
            }
            store.update("UPDATE pacientes SET estado = estado_previo, estado_previo = NULL,"
                    + " actualizado_en = ? WHERE id = ?", store.now(), id);
            store.audit("desarchivar_paciente", "paciente", id);
            return null;
        });
    }

    public Patient find(long id) {
        return store.read(() -> store.one(SELECT + " WHERE p.id = ?", Patients::patient, id));
    }

    /**
     * Patients whose full name contains every word of {@code text}, or whose phone contains its
     * digits, ignoring case and accents (RQ-04). An empty text lists them all. Pages start at 0.
     */
    public Page search(String text, Filter filter, int page, int pageSize) {
        if (page < 0 || pageSize <= 0) {
            throw new IllegalArgumentException("Invalid page");
        }
        String state = filter == Filter.ARCHIVED ? "p.estado = 'archivado'"
                : "p.estado <> 'archivado'";
        List<Object> values = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE ").append(state);
        String folded = Store.fold(text);
        if (!folded.isEmpty()) {
            List<String> words = new ArrayList<>();
            for (String word : folded.split(" ")) {
                words.add("instr(sayab_fold(" + fullName("p.") + "), ?) > 0");
                values.add(word);
            }
            where.append(" AND ((").append(String.join(" AND ", words)).append(')');
            // Digits and separators only: it may also be a phone number.
            if (folded.matches("[0-9 ()+.-]+") && !Store.digits(folded).isEmpty()) {
                where.append(" OR instr(sayab_digits(p.telefono), ?) > 0");
                values.add(Store.digits(folded));
            }
            where.append(')');
        }
        List<Object> paged = new ArrayList<>(values);
        paged.add(pageSize);
        paged.add((long) page * pageSize);
        return store.read(() -> new Page(
                store.list(SELECT + where + " ORDER BY sayab_fold(p.apellido_paterno),"
                        + " sayab_fold(p.apellido_materno), sayab_fold(p.nombre), p.id"
                        + " LIMIT ? OFFSET ?", Patients::patient, paged.toArray()),
                store.one("SELECT count(*) FROM pacientes p" + where, r -> r.getInt(1),
                        values.toArray())));
    }

    public Counts counts() {
        return store.read(() -> store.one("SELECT count(*),"
                + " count(*) FILTER (WHERE estado <> 'archivado'),"
                + " count(*) FILTER (WHERE estado = 'archivado') FROM pacientes",
                r -> new Counts(r.getInt(1), r.getInt(2), r.getInt(3))));
    }

    /** Refuses an archived patient: no new appointments or notes. */
    void requireNotArchived(long id) throws SQLException {
        if (find(id).state() == State.ARCHIVED) {
            throw new ClinicException.NotAllowed(
                    "El paciente está archivado. Primero hay que desarchivarlo.");
        }
    }

    private List<Long> duplicates(long id, Data data) throws SQLException {
        String phone = Store.digits(data.phone());
        if (phone.isEmpty()) {
            return List.of();
        }
        String name = String.join(" ", Objects.toString(data.givenNames(), ""),
                Objects.toString(data.paternalSurname(), ""),
                Objects.toString(data.maternalSurname(), ""));
        return store.list("SELECT id FROM pacientes WHERE id <> ?"
                + " AND sayab_fold(" + fullName("") + ") = ? AND sayab_digits(telefono) = ?"
                + " ORDER BY id", r -> r.getLong(1), id, Store.fold(name), phone);
    }

    private static String fullName(String prefix) {
        return prefix + "nombre || ' ' || coalesce(" + prefix + "apellido_paterno, '') || ' '"
                + " || coalesce(" + prefix + "apellido_materno, '')";
    }

    private static Patient patient(ResultSet result) throws SQLException {
        String sex = result.getString("sexo");
        String birth = result.getString("fecha_nacimiento");
        Data data = new Data(result.getString("nombre"), result.getString("apellido_paterno"),
                result.getString("apellido_materno"), sex == null ? null : Sex.valueOf(sex),
                birth == null ? null : LocalDate.parse(birth),
                BloodGroup.of(result.getString("grupo_sanguineo")),
                result.getString("telefono"), result.getString("curp"),
                result.getString("correo"), result.getString("direccion"));
        return new Patient(result.getLong("id"), data, State.of(result.getString("estado")),
                State.of(result.getString("estado_previo")),
                Store.stamp(result.getString("archivado_en")));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static void requireMinimum(Data data) {
        if (data.givenNames() == null || data.phone() == null) {
            throw new ClinicException.MissingData("Faltan el nombre o el teléfono.");
        }
    }

    private static void requireAll(Data data) {
        requireMinimum(data);
        if ((data.paternalSurname() == null && data.maternalSurname() == null)
                || data.sex() == null || data.birthDate() == null || data.bloodGroup() == null) {
            throw new ClinicException.MissingData("Faltan datos obligatorios del paciente: un"
                    + " apellido, sexo, fecha de nacimiento o grupo sanguíneo.");
        }
    }
}
