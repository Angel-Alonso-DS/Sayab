package app.sayab.ui.agenda;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.Unsaved;
import app.sayab.ui.common.DateInput;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.TimeInput;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.Set;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableSet;

/** Scheduling (P-17), for a registered patient or a new one with name and phone. */
public final class ScheduleModel implements Unsaved {

    /** What may be missing or wrong. */
    public enum Field { DATE, TIME, PATIENT, NAME, PHONE }

    public final DateInput day = DateInput.ahead();
    public final ObjectProperty<LocalDate> date = day.value;
    public final ObservableSet<Field> invalid = FXCollections.observableSet();
    public final TimeInput clock = new TimeInput();
    public final ObjectProperty<LocalTime> time = clock.value;
    public final BooleanProperty newPatient = new SimpleBooleanProperty();
    public final StringProperty query = new SimpleStringProperty("");
    public final ObservableList<Patients.Patient> matches = FXCollections.observableArrayList();
    /** A search has come back without anyone. */
    public final BooleanProperty noMatch = new SimpleBooleanProperty();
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
    /** The patient the dialog was opened for; choosing it is not something typed. */
    private Patients.Patient preset;

    public ScheduleModel(AppContext context, LocalDateTime start, Runnable scheduled) {
        this.context = context;
        this.scheduled = scheduled;
        date.set(start.toLocalDate());
        time.set(start.toLocalTime());
        query.addListener((observed, old, text) -> search(text));
        day.text.addListener((observed, old, now) -> invalid.remove(Field.DATE));
        clock.text.addListener((observed, old, now) -> invalid.remove(Field.TIME));
        selected.addListener((observed, old, now) -> invalid.remove(Field.PATIENT));
        name.addListener((observed, old, now) -> invalid.remove(Field.NAME));
        phone.addListener((observed, old, now) -> invalid.remove(Field.PHONE));
    }

    /** Opens with that patient already chosen. */
    public void choose(long patientId) {
        context.worker().run(() -> context.clinic().patients().find(patientId), found -> {
            preset = found;
            selected.set(found);
        }, this::fail);
    }

    private void search(String text) {
        int request = ++latest;
        noMatch.set(false);
        if (text.isBlank()) {
            matches.clear();
            return;
        }
        context.worker().run(() -> context.clinic().patients()
                .search(text, Patients.Filter.ACTIVE, 0, 8), found -> {
                    if (request == latest) {
                        matches.setAll(found.patients());
                        noMatch.set(found.patients().isEmpty());
                    }
                }, this::fail);
    }

    @Override
    public boolean dirty() {
        return !done && (selected.get() != preset || !query.get().isBlank()
                || !name.get().isBlank() || !phone.get().isBlank());
    }

    public void save() {
        if (working || done) {
            return;
        }
        error.set(null);
        if (!validate()) {
            return;
        }
        if (!newPatient.get()) {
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

    // Marks what is missing or wrong. Each field says its own; the foot of the form does not.
    private boolean validate() {
        boolean badDate = !day.commit();
        boolean badTime = !clock.commit();
        Set<Field> wanting = EnumSet.noneOf(Field.class);
        if (date.get() == null) {
            wanting.add(Field.DATE);
        }
        // The time field writes its own reason when what is typed is no time.
        if (time.get() == null && !badTime) {
            wanting.add(Field.TIME);
        }
        if (!newPatient.get()) {
            if (selected.get() == null) {
                wanting.add(Field.PATIENT);
            }
        } else {
            if (name.get().isBlank()) {
                wanting.add(Field.NAME);
            }
            if (phone.get().isBlank()) {
                wanting.add(Field.PHONE);
            }
        }
        invalid.clear();
        invalid.addAll(wanting);
        return !badDate && !badTime && wanting.isEmpty();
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
                }, failure -> {
                    working = false;
                    TakenTime.explain(context, failure,
                            () -> context.clinic().appointments().conflictAt(start), error::set);
                });
    }

    private void fail(Throwable failure) {
        working = false;
        error.set(Messages.of(failure));
    }
}
