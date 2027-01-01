package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.DateInput;
import app.sayab.ui.common.DateText;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.TimeInput;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.concurrent.Callable;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** One appointment (P-18): reschedule, cancel, not shown and done. */
public final class DetailModel {

    public final ObjectProperty<Appointments.Appointment> appointment =
            new SimpleObjectProperty<>();
    public final StringProperty name = new SimpleStringProperty("");
    public final StringProperty phone = new SimpleStringProperty("");
    public final DateInput day = DateInput.ahead();
    public final ObjectProperty<LocalDate> date = day.value;
    public final TimeInput clock = new TimeInput();
    public final ObjectProperty<LocalTime> time = clock.value;
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;
    private final long id;
    private final Runnable changed;
    private boolean working;

    private static final String MISSING = "Falta este dato.";

    public DetailModel(AppContext context, long id, Runnable changed) {
        this.context = context;
        this.id = id;
        this.changed = changed;
    }

    private record Loaded(Appointments.Appointment appointment, Patients.Data patient) {
    }

    public void load() {
        context.worker().run(() -> {
            Clinic clinic = context.clinic();
            Appointments.Appointment found = clinic.appointments().find(id);
            return new Loaded(found, clinic.patients().find(found.patientId()).data());
        }, loaded -> {
            name.set(Labels.name(loaded.patient()));
            phone.set(loaded.patient().phone());
            date.set(loaded.appointment().start().toLocalDate());
            time.set(loaded.appointment().start().toLocalTime());
            appointment.set(loaded.appointment());
        }, failure -> error.set(Messages.of(failure)));
    }

    /** Only a pending appointment can change. */
    public boolean pending() {
        return appointment.get() != null
                && appointment.get().status() == Appointments.Status.PENDING;
    }

    /** Whether another date or time was chosen and not applied. */
    public boolean edited() {
        if (!pending()) {
            return false;
        }
        LocalDateTime start = appointment.get().start();
        return !day.text.get().equals(Formats.typed(start.toLocalDate()))
                || !clock.text.get().equals(Formats.time(start.toLocalTime()));
    }

    public void reschedule() {
        boolean goodDate = day.commit();
        boolean goodTime = clock.commit();
        // What is wrong with a field is said under it, and only there.
        if (date.get() == null) {
            day.error.set(goodDate ? MISSING : DateText.problem(day.text.get()));
        }
        if (goodTime && time.get() == null) {
            clock.error.set(MISSING);
        }
        if (date.get() == null || time.get() == null) {
            error.set(null);
            return;
        }
        LocalDateTime start = LocalDateTime.of(date.get(), time.get());
        change(() -> context.clinic().appointments().reschedule(id, start),
                () -> context.clinic().appointments().conflictOfMoving(id, start));
    }

    public void cancel() {
        change(() -> context.clinic().appointments().cancel(id));
    }

    public void markMissed() {
        change(() -> context.clinic().appointments().markMissed(id));
    }

    public void markDone() {
        change(() -> context.clinic().appointments().markDone(id));
    }

    private void change(Runnable operation) {
        change(operation, Optional::empty);
    }

    private void change(Runnable operation,
            Callable<Optional<Appointments.Appointment>> conflict) {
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
            changed.run();
        }, failure -> {
            working = false;
            TakenTime.explain(context, failure, conflict, error::set);
        });
    }
}
