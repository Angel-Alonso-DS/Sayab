package app.sayab.ui.patients;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Notes;
import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import java.util.List;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** The summary of a patient (P-08), with archiving (RQ-05) and open notes (RQ-11). */
public final class PatientRecordModel {

    public final ObjectProperty<Patients.Patient> patient = new SimpleObjectProperty<>();
    public final ObservableList<String> pendingAppointments =
            FXCollections.observableArrayList();
    public final ObservableList<String> openNotes = FXCollections.observableArrayList();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;
    private final long id;
    private boolean working;

    public PatientRecordModel(AppContext context, long id) {
        this.context = context;
        this.id = id;
    }

    private record Loaded(Patients.Patient patient, List<String> appointments,
            List<String> notes) {
    }

    public void load() {
        context.worker().run(this::read, loaded -> {
            patient.set(loaded.patient());
            pendingAppointments.setAll(loaded.appointments());
            openNotes.setAll(loaded.notes());
        }, this::fail);
    }

    private Loaded read() {
        Clinic clinic = context.clinic();
        return new Loaded(clinic.patients().find(id),
                clinic.appointments().pendingOf(id).stream()
                        .map(PatientRecordModel::describe)
                        .toList(),
                clinic.notes().pendingToClose().stream()
                        .filter(p -> p.patientId() == id)
                        .map(p -> (p.kind() == Notes.Kind.NOTE ? "Nota" : "Nota aclaratoria")
                                + " del " + Formats.date(p.createdAt(), context.clock().getZone()))
                        .toList());
    }

    private static String describe(Appointments.Appointment appointment) {
        return Formats.date(appointment.start().toLocalDate()) + " "
                + Formats.time(appointment.start());
    }

    public void archive(boolean cancelPendingAppointments) {
        change(() -> context.clinic().patients().archive(id, cancelPendingAppointments));
    }

    public void unarchive() {
        change(() -> context.clinic().patients().unarchive(id));
    }

    private void change(Runnable operation) {
        if (working) {
            return;
        }
        working = true;
        error.set(null);
        context.worker().run(() -> {
            operation.run();
            return null;
        }, ignored -> {
            working = false;
            load();
        }, failure -> {
            working = false;
            fail(failure);
        });
    }

    private void fail(Throwable failure) {
        error.set(Messages.of(failure));
    }
}
