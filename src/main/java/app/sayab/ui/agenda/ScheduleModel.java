package app.sayab.ui.agenda;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.Unsaved;
import app.sayab.ui.common.Labels;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** Scheduling (P-17), for a registered patient or a new one with name and phone. */
public final class ScheduleModel implements Unsaved {

    public final ObjectProperty<LocalDate> date = new SimpleObjectProperty<>();
    public final ObjectProperty<LocalTime> time = new SimpleObjectProperty<>();
    public final BooleanProperty newPatient = new SimpleBooleanProperty();
    public final StringProperty query = new SimpleStringProperty("");
    public final ObservableList<Patients.Patient> matches = FXCollections.observableArrayList();
    public final ObjectProperty<Patients.Patient> selected = new SimpleObjectProperty<>();
    public final StringProperty name = new SimpleStringProperty("");
    public final StringProperty phone = new SimpleStringProperty("");
    public final ObservableList<String> duplicates = FXCollections.observableArrayList();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;
    private final Runnable scheduled;
    private boolean working;
    private boolean done;
    private int latest;

    public ScheduleModel(AppContext context, LocalDateTime start, Runnable scheduled) {
        this.context = context;
        this.scheduled = scheduled;
        date.set(start.toLocalDate());
        time.set(start.toLocalTime());
        query.addListener((observed, old, text) -> search(text));
    }

    private void search(String text) {
        int request = ++latest;
        if (text.isBlank()) {
            matches.clear();
            return;
        }
        context.worker().run(() -> context.clinic().patients()
                .search(text, Patients.Filter.ACTIVE, 0, 8), found -> {
                    if (request == latest) {
                        matches.setAll(found.patients());
                    }
                }, this::fail);
    }

    @Override
    public boolean dirty() {
        return !done && (selected.get() != null || !query.get().isBlank()
                || !name.get().isBlank() || !phone.get().isBlank());
    }

    public void save() {
        if (working || done) {
            return;
        }
        error.set(null);
        if (date.get() == null || time.get() == null) {
            error.set("Elija la fecha y la hora.");
            return;
        }
        if (!newPatient.get()) {
            if (selected.get() == null) {
                error.set("Elija un paciente.");
                return;
            }
            store();
            return;
        }
        working = true;
        Patients.Data data = new Patients.Data(name.get(), null, null, null, null, null,
                phone.get(), null, null, null);
        context.worker().run(() -> {
            Patients patients = context.clinic().patients();
            return patients.possibleDuplicates(data).stream()
                    .map(id -> Labels.name(patients.find(id).data()))
                    .toList();
        }, found -> {
            working = false;
            if (found.isEmpty()) {
                store();
            } else {
                duplicates.setAll(found);
            }
        }, this::fail);
    }

    public void saveDespiteDuplicates() {
        duplicates.clear();
        store();
    }

    public void review() {
        duplicates.clear();
    }

    private void store() {
        if (working || done) {
            return;
        }
        working = true;
        LocalDateTime start = LocalDateTime.of(date.get(), time.get());
        boolean isNew = newPatient.get();
        String typedName = name.get();
        String typedPhone = phone.get();
        Patients.Patient chosen = selected.get();
        context.worker().run(() -> isNew
                ? context.clinic().appointments()
                        .scheduleWithNewPatient(typedName, typedPhone, start).appointmentId()
                : context.clinic().appointments().schedule(chosen.id(), start),
                id -> {
                    working = false;
                    done = true;
                    scheduled.run();
                }, this::fail);
    }

    private void fail(Throwable failure) {
        working = false;
        error.set(Messages.of(failure));
    }
}
