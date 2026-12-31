package app.sayab.ui.home;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Notes;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.util.List;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Home (P-03): a prototype, RQ-29 is not approved yet. */
public final class HomeModel {

    public record Visit(long appointmentId, String time, String name,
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

    static final String OVERDUE = "Respaldo atrasado: hace más de 3 días sin un respaldo en la"
            + " carpeta elegida.";

    public final ObservableList<Visit> today = FXCollections.observableArrayList();
    public final ObservableList<Draft> drafts = FXCollections.observableArrayList();
    public final ObservableList<String> notices = FXCollections.observableArrayList();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;

    public HomeModel(AppContext context) {
        this.context = context;
    }

    private record Loaded(List<Visit> today, List<Draft> drafts) {
    }

    /** The day first; the checks that take longer come after it. */
    public void load() {
        notices.clear();
        context.worker().run(() -> {
            Clinic clinic = context.clinic();
            List<Visit> visits = clinic.appointments().today().stream()
                    .map(a -> new Visit(a.id(), Formats.time(a.start()),
                            name(clinic, a.patientId()), a.status()))
                    .toList();
            List<Draft> open = clinic.notes().pendingToClose().stream()
                    .map(p -> new Draft(p.patientId(), name(clinic, p.patientId()),
                            p.kind() == Notes.Kind.NOTE ? "Nota" : "Nota aclaratoria",
                            Formats.date(p.createdAt(), context.clock().getZone())))
                    .toList();
            return new Loaded(visits, open);
        }, loaded -> {
            today.setAll(loaded.today());
            drafts.setAll(loaded.drafts());
        }, this::fail);
        context.worker().run(() -> context.backups().overdue(), overdue -> {
            if (overdue) {
                notices.add(OVERDUE);
            }
        }, this::fail);
        context.worker().run(() -> context.backups().missingOrDamagedDocuments(), missing -> {
            if (missing > 0) {
                notices.add("Documentos faltantes o dañados: " + missing + ".");
            }
        }, this::fail);
    }

    private static String name(Clinic clinic, long patientId) {
        return Labels.name(clinic.patients().find(patientId).data());
    }

    private void fail(Throwable failure) {
        error.set(Messages.of(failure));
    }
}
