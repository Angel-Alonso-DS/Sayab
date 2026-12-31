package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** The week or the day on screen (P-16). */
public final class AgendaModel {

    /** The grid and the name of the patient of each appointment in it. */
    public record Shown(AgendaLayout.Grid grid, Map<Long, String> names) {

        @Override
        public String toString() {
            return "Shown " + grid.firstDay();
        }
    }

    public final BooleanProperty weekly = new SimpleBooleanProperty(true);
    public final ObjectProperty<LocalDate> anchor = new SimpleObjectProperty<>();
    public final ObjectProperty<Shown> shown = new SimpleObjectProperty<>();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;
    private int latest;

    public AgendaModel(AppContext context) {
        this.context = context;
        anchor.set(LocalDate.now(context.clock()));
        weekly.addListener((observed, old, now) -> load());
    }

    /** By the clock of the application, which the tests set. */
    public LocalDateTime now() {
        return LocalDateTime.now(context.clock());
    }

    public LocalDate firstDay() {
        return weekly.get()
                ? anchor.get().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                : anchor.get();
    }

    public int days() {
        return weekly.get() ? 7 : 1;
    }

    public String title() {
        LocalDate first = firstDay();
        return weekly.get()
                ? Formats.date(first) + " – " + Formats.date(first.plusDays(6))
                : Formats.dayName(first) + " " + Formats.date(first);
    }

    public void previous() {
        move(-1);
    }

    public void next() {
        move(1);
    }

    private void move(int steps) {
        anchor.set(anchor.get().plusDays(steps * (long) days()));
        load();
    }

    public void today() {
        anchor.set(LocalDate.now(context.clock()));
        load();
    }

    public void load() {
        LocalDate first = firstDay();
        int days = days();
        int request = ++latest;
        context.worker().run(() -> {
            Clinic clinic = context.clinic();
            List<Appointments.Appointment> found = days == 7
                    ? clinic.appointments().inWeek(first) : clinic.appointments().onDay(first);
            Map<Long, String> names = new HashMap<>();
            for (Appointments.Appointment appointment : found) {
                names.put(appointment.id(), Labels.name(
                        clinic.patients().find(appointment.patientId()).data()));
            }
            return new Shown(AgendaLayout.layout(found, first, days), names);
        }, result -> {
            if (request == latest) {
                shown.set(result);
                error.set(null);
            }
        }, failure -> error.set(Messages.of(failure)));
    }
}
