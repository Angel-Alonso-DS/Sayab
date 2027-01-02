package app.sayab.ui.home;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Notes;
import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Home (P-03): a prototype, RQ-29 is not approved yet. */
public final class HomeModel {

    public record Visit(long appointmentId, String time, String name, String phone,
            Appointments.Status status) {

        @Override
        public String toString() {
            return "Visit " + appointmentId;
        }
    }

    public record Draft(long patientId, String name, String kind, String since) {

        @Override
        public String toString() {
            return "Draft";
        }
    }

    public record Recent(long patientId, String name, String phone, String age, String sex) {

        @Override
        public String toString() {
            return "Recent " + patientId;
        }
    }

    static final String OVERDUE = "Lleva más de 3 días sin un respaldo en la carpeta elegida."
            + " Sayab lo intentará de nuevo al cerrar.";
    static final String INCOMPLETE =
            "El último respaldo en la carpeta elegida quedó incompleto.";
    static final String NO_NEXT = "Sin más citas hoy";
    private static final int RECENT = 5;

    public final ObservableList<Visit> today = FXCollections.observableArrayList();
    public final ObservableList<Draft> drafts = FXCollections.observableArrayList();
    public final ObservableList<Recent> recent = FXCollections.observableArrayList();
    public final ObservableList<String> notices = FXCollections.observableArrayList();
    /** The next pending appointment of today: time and name. */
    public final StringProperty next = new SimpleStringProperty("");
    /** Both count only today; cancelled appointments are not visits. */
    public final IntegerProperty pending = new SimpleIntegerProperty();
    public final IntegerProperty visits = new SimpleIntegerProperty();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;

    public HomeModel(AppContext context) {
        this.context = context;
    }

    private record Loaded(List<Visit> today, List<Draft> drafts, List<Recent> recent,
            String next, int pending, int visits) {
    }

    /** The day first; the checks that take longer come after it. */
    public void load() {
        notices.clear();
        context.worker().run(this::read, loaded -> {
            today.setAll(loaded.today());
            drafts.setAll(loaded.drafts());
            recent.setAll(loaded.recent());
            next.set(loaded.next());
            pending.set(loaded.pending());
            visits.set(loaded.visits());
        }, this::fail);
        context.worker().run(() -> context.backups().overdue(), overdue -> {
            if (overdue) {
                notices.add(OVERDUE);
            }
        }, this::fail);
        context.worker().run(this::documents, notice -> notice.ifPresent(notices::add),
                this::fail);
    }

    // No document is opened: existence, size and what the latest checks noted (D-053).
    private Optional<String> documents() {
        int missing = context.backups().missingOrDamagedDocuments();
        if (missing > 0) {
            return Optional.of("Documentos faltantes o dañados: " + missing + ".");
        }
        return context.backups().lastIncomplete() ? Optional.of(INCOMPLETE) : Optional.empty();
    }

    private Loaded read() {
        Clinic clinic = context.clinic();
        LocalDateTime now = LocalDateTime.now(context.clock());
        List<Appointments.Appointment> appointments = clinic.appointments().today();
        List<Visit> all = appointments.stream()
                .map(a -> {
                    Patients.Data data = clinic.patients().find(a.patientId()).data();
                    return new Visit(a.id(), Formats.time(a.start()), Labels.name(data),
                            data.phone(), a.status());
                })
                .toList();
        String upcoming = appointments.stream()
                .filter(a -> a.status() == Appointments.Status.PENDING
                        && !a.start().isBefore(now))
                .findFirst()
                .map(a -> Formats.time(a.start()) + " con "
                        + clinic.patients().find(a.patientId()).data().givenNames())
                .orElse(NO_NEXT);
        List<Draft> open = clinic.notes().pendingToClose().stream()
                .map(p -> new Draft(p.patientId(),
                        Labels.name(clinic.patients().find(p.patientId()).data()),
                        p.kind() == Notes.Kind.NOTE ? "Nota" : "Nota aclaratoria",
                        Formats.date(p.createdAt(), context.clock().getZone())))
                .toList();
        LocalDate day = now.toLocalDate();
        List<Recent> latest = clinic.patients().recent(RECENT).stream()
                .map(p -> new Recent(p.id(), Labels.name(p.data()), p.data().phone(),
                        Labels.age(p.data().birthDate(), day),
                        p.data().sex() == null ? "—" : Labels.sex(p.data().sex())))
                .toList();
        return new Loaded(all, open, latest, upcoming,
                (int) appointments.stream()
                        .filter(a -> a.status() == Appointments.Status.PENDING).count(),
                (int) appointments.stream()
                        .filter(a -> a.status() != Appointments.Status.CANCELLED).count());
    }

    private void fail(Throwable failure) {
        error.set(Messages.of(failure));
    }
}
