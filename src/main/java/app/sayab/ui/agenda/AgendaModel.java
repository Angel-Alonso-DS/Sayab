package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** The week or the day on screen (P-16), with its side panel and the search. */
public final class AgendaModel {

    /** The grid and the name of the patient of each appointment in it. */
    public record Shown(AgendaLayout.Grid grid, Map<Long, String> names) {

        @Override
        public String toString() {
            return "Shown " + grid.firstDay();
        }
    }

    /** An appointment named in a list: of today, or found by the search. */
    public record Entry(long appointmentId, LocalDateTime start, String name) {

        @Override
        public String toString() {
            return "Entry " + appointmentId;
        }
    }

    /** How many appointments a search shows. */
    private static final int LISTED = 8;

    public final BooleanProperty weekly = new SimpleBooleanProperty(true);
    public final ObjectProperty<LocalDate> anchor = new SimpleObjectProperty<>();
    /** The month of the small calendar. */
    public final ObjectProperty<YearMonth> month = new SimpleObjectProperty<>();
    public final ObjectProperty<Shown> shown = new SimpleObjectProperty<>();
    public final ObservableList<Entry> todays = FXCollections.observableArrayList();
    public final StringProperty query = new SimpleStringProperty("");
    /** The first pending appointments of all the patients that match the query. */
    public final ObservableList<Entry> found = FXCollections.observableArrayList();
    public final BooleanProperty nothingFound = new SimpleBooleanProperty();
    /** There are more appointments than those listed. */
    public final BooleanProperty moreFound = new SimpleBooleanProperty();
    /** The appointment that was searched for; 0 for none. */
    public final LongProperty highlighted = new SimpleLongProperty();
    public final StringProperty error = new SimpleStringProperty();

    private final AppContext context;
    private int latest;
    private int latestSearch;

    public AgendaModel(AppContext context) {
        this.context = context;
        anchor.set(LocalDate.now(context.clock()));
        month.set(YearMonth.from(anchor.get()));
        anchor.addListener((observed, old, now) -> month.set(YearMonth.from(now)));
        weekly.addListener((observed, old, now) -> load());
        query.addListener((observed, old, now) -> search());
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
        pick(anchor.get().plusDays(steps * (long) days()));
    }

    public void today() {
        pick(LocalDate.now(context.clock()));
    }

    /** Takes the grid to the week or the day of that date. */
    public void pick(LocalDate day) {
        highlighted.set(0);
        anchor.set(day);
        load();
    }

    public void thisWeek() {
        highlighted.set(0);
        anchor.set(LocalDate.now(context.clock()));
        if (weekly.get()) {
            load();
        } else {
            // Loads by itself.
            weekly.set(true);
        }
    }

    public void previousMonth() {
        month.set(month.get().minusMonths(1));
    }

    public void nextMonth() {
        month.set(month.get().plusMonths(1));
    }

    /** Takes the grid to an appointment found and marks it. */
    public void choose(Entry entry) {
        query.set("");
        highlighted.set(entry.appointmentId());
        anchor.set(entry.start().toLocalDate());
        load();
    }

    private void search() {
        String text = query.get();
        int request = ++latestSearch;
        nothingFound.set(false);
        if (text.isBlank()) {
            moreFound.set(false);
            found.clear();
            return;
        }
        context.worker().run(() -> {
            Clinic clinic = context.clinic();
            return clinic.patients().search(text, Patients.Filter.ACTIVE, 0, Integer.MAX_VALUE)
                    .patients().stream()
                    .flatMap(patient -> clinic.appointments().pendingOf(patient.id()).stream()
                            .map(a -> new Entry(a.id(), a.start(), Labels.name(patient.data()))))
                    .sorted(Comparator.comparing(Entry::start))
                    .toList();
        }, result -> {
            if (request == latestSearch) {
                // Before the list: it is drawn when the list changes.
                moreFound.set(result.size() > LISTED);
                found.setAll(result.subList(0, Math.min(LISTED, result.size())));
                nothingFound.set(result.isEmpty());
            }
        }, failure -> error.set(Messages.of(failure)));
    }

    private record Loaded(Shown shown, List<Entry> todays) {
    }

    public void load() {
        LocalDate first = firstDay();
        int days = days();
        int request = ++latest;
        context.worker().run(() -> {
            Clinic clinic = context.clinic();
            List<Appointments.Appointment> wanted = days == 7
                    ? clinic.appointments().inWeek(first) : clinic.appointments().onDay(first);
            Map<Long, String> names = new HashMap<>();
            for (Appointments.Appointment appointment : wanted) {
                names.put(appointment.id(), name(clinic, appointment.patientId()));
            }
            List<Entry> today = clinic.appointments().today().stream()
                    .filter(a -> a.status() != Appointments.Status.CANCELLED)
                    .map(a -> new Entry(a.id(), a.start(), name(clinic, a.patientId())))
                    .toList();
            return new Loaded(
                    new Shown(AgendaLayout.layout(wanted, first, days), names), today);
        }, loaded -> {
            if (request == latest) {
                todays.setAll(loaded.todays());
                shown.set(loaded.shown());
                error.set(null);
            }
        }, failure -> error.set(Messages.of(failure)));
    }

    private static String name(Clinic clinic, long patientId) {
        return Labels.name(clinic.patients().find(patientId).data());
    }
}
