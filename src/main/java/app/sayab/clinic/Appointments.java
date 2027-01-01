package app.sayab.clinic;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

/** The agenda (RQ-20 to RQ-25). Times are local. */
public final class Appointments {

    public enum Status {
        PENDING("pendiente"), DONE("realizada"), MISSED("no_se_presento"),
        CANCELLED("cancelada");

        private final String code;

        Status(String code) {
            this.code = code;
        }

        static Status of(String code) {
            for (Status status : values()) {
                if (status.code.equals(code)) {
                    return status;
                }
            }
            throw new IllegalStateException("Unknown status");
        }
    }

    public record Appointment(long id, long patientId, LocalDateTime start, LocalDateTime end,
            Status status) {
    }

    /** An appointment scheduled together with its new patient. */
    public record Scheduled(long appointmentId, Patients.Saved patient) {
    }

    private static final DateTimeFormatter MINUTE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");

    private final Store store;
    private final Patients patients;

    Appointments(Store store, Patients patients) {
        this.store = store;
        this.patients = patients;
    }

    /** Schedules with the configured duration (RQ-20). */
    public long schedule(long patientId, LocalDateTime start) {
        return store.transaction(() -> {
            patients.requireNotArchived(patientId);
            return store.insert("INSERT INTO citas (paciente_id, inicio, duracion_min,"
                    + " creado_en) VALUES (?, ?,"
                    + " (SELECT duracion_cita_min FROM configuracion), ?)",
                    patientId, text(start), store.now());
        });
    }

    /** Creates the patient with name and phone and the appointment, or neither (RQ-02). */
    public Scheduled scheduleWithNewPatient(String name, String phone, LocalDateTime start) {
        return store.transaction(() -> {
            Patients.Saved patient = patients.createIncomplete(name, phone);
            return new Scheduled(schedule(patient.id(), start), patient);
        });
    }

    /** Moves a pending appointment. The former time is kept by the schema (RQ-22). */
    public void reschedule(long id, LocalDateTime start) {
        store.transaction(() -> {
            Appointment current = requirePending(id);
            patients.requireNotArchived(current.patientId());
            if (text(current.start()).equals(text(start))) {
                return null;
            }
            store.update("UPDATE citas SET inicio = ? WHERE id = ?", text(start), id);
            store.audit("reprogramar_cita", "cita", id);
            return null;
        });
    }

    public void cancel(long id) {
        store.transaction(() -> {
            setStatus(id, Status.CANCELLED);
            store.audit("cancelar_cita", "cita", id);
            return null;
        });
    }

    public void markMissed(long id) {
        store.transaction(() -> {
            setStatus(id, Status.MISSED);
            return null;
        });
    }

    public void markDone(long id) {
        store.transaction(() -> {
            setStatus(id, Status.DONE);
            return null;
        });
    }

    /** The first appointment in the way of a new one at {@code start}, if any. */
    public Optional<Appointment> conflictAt(LocalDateTime start) {
        return store.read(() -> conflict(start, "(SELECT duracion_cita_min FROM configuracion)",
                0));
    }

    /** The same for moving an appointment, which keeps its length. */
    public Optional<Appointment> conflictOfMoving(long id, LocalDateTime start) {
        return store.read(() -> conflict(start,
                "(SELECT duracion_min FROM citas WHERE id = " + id + ")", id));
    }

    private Optional<Appointment> conflict(LocalDateTime start, String minutes, long except)
            throws SQLException {
        // The rule of the triggers of the schema.
        return store.optional("SELECT * FROM citas WHERE id <> ? AND estado <> 'cancelada'"
                + " AND inicio < strftime('%Y-%m-%d %H:%M', ?, '+' || " + minutes
                + " || ' minutes') AND fin > ? ORDER BY inicio, id LIMIT 1",
                Appointments::appointment, except, text(start), text(start));
    }

    public Appointment find(long id) {
        return store.read(() -> store.one("SELECT * FROM citas WHERE id = ?",
                Appointments::appointment, id));
    }

    public List<Appointment> onDay(LocalDate day) {
        return between(day, day.plusDays(1));
    }

    /** Monday to Sunday of the week of {@code day}. */
    public List<Appointment> inWeek(LocalDate day) {
        LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return between(monday, monday.plusWeeks(1));
    }

    public List<Appointment> today() {
        return onDay(store.today());
    }

    /** Pending appointments of a patient, to ask about them before archiving. */
    public List<Appointment> pendingOf(long patientId) {
        return store.read(() -> store.list("SELECT * FROM citas WHERE paciente_id = ?"
                + " AND estado = 'pendiente' ORDER BY inicio, id",
                Appointments::appointment, patientId));
    }

    private List<Appointment> between(LocalDate from, LocalDate to) {
        // "uuuu-MM-dd" sorts before every time of that day.
        return store.read(() -> store.list("SELECT * FROM citas WHERE inicio >= ?"
                + " AND inicio < ? ORDER BY inicio, id", Appointments::appointment, from, to));
    }

    private Appointment requirePending(long id) throws SQLException {
        Appointment current = find(id);
        if (current.status() != Status.PENDING) {
            throw new ClinicException.NotAllowed("La cita ya no está pendiente.");
        }
        return current;
    }

    private void setStatus(long id, Status status) throws SQLException {
        requirePending(id);
        store.update("UPDATE citas SET estado = ? WHERE id = ?", status.code, id);
    }

    private static String text(LocalDateTime time) {
        return MINUTE.format(time.truncatedTo(ChronoUnit.MINUTES));
    }

    private static Appointment appointment(ResultSet result) throws SQLException {
        return new Appointment(result.getLong("id"), result.getLong("paciente_id"),
                LocalDateTime.parse(result.getString("inicio"), MINUTE),
                LocalDateTime.parse(result.getString("fin"), MINUTE),
                Status.of(result.getString("estado")));
    }
}
