package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Labels;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** The search and paged list of patients (P-04). */
public final class PatientsModel {

    public static final int PAGE_SIZE = 10;
    /** How many page numbers are on screen at once. */
    static final int NUMBERS = 5;

    public final StringProperty query = new SimpleStringProperty("");
    public final ObjectProperty<Patients.Filter> filter =
            new SimpleObjectProperty<>(Patients.Filter.ACTIVE);
    public final IntegerProperty page = new SimpleIntegerProperty();
    public final IntegerProperty total = new SimpleIntegerProperty();
    public final ObservableList<Patients.Patient> rows = FXCollections.observableArrayList();
    /** Of all patients, whatever is being searched. */
    public final ObjectProperty<Patients.Counts> counts =
            new SimpleObjectProperty<>(new Patients.Counts(0, 0, 0));
    public final StringProperty error = new SimpleStringProperty();
    /** What the table says when it has no rows. */
    public final StringProperty empty = new SimpleStringProperty("");

    private final AppContext context;
    private int latest;

    public PatientsModel(AppContext context) {
        this.context = context;
        query.addListener((observed, old, now) -> first());
        filter.addListener((observed, old, now) -> first());
    }

    private void first() {
        page.set(0);
        load();
    }

    private record Loaded(Patients.Page found, Patients.Counts counts) {
    }

    public void load() {
        String text = query.get();
        Patients.Filter wanted = filter.get();
        int number = page.get();
        int search = ++latest;
        context.worker().run(() -> {
            Patients patients = context.clinic().patients();
            return new Loaded(patients.search(text, wanted, number, PAGE_SIZE),
                    patients.counts());
        }, loaded -> {
            // A later search has already been asked for.
            if (search != latest) {
                return;
            }
            counts.set(loaded.counts());
            total.set(loaded.found().total());
            // Archiving may leave the page in sight without anything.
            if (number >= pages()) {
                page.set(pages() - 1);
                load();
                return;
            }
            empty.set(emptyText(loaded.counts(), text, wanted));
            rows.setAll(loaded.found().patients());
            error.set(null);
        }, failure -> error.set(Messages.of(failure)));
    }

    // Why there is nothing: no patient yet, none that matches, or none of that kind.
    private static String emptyText(Patients.Counts counts, String text, Patients.Filter filter) {
        if (counts.total() == 0) {
            return "Todavía no hay pacientes.";
        }
        if (!text.isBlank()) {
            return "Ningún paciente coincide con la búsqueda.";
        }
        // With patients and no search, the list in sight is the one without any.
        return filter == Patients.Filter.ARCHIVED ? "No hay pacientes archivados."
                : "No hay pacientes activos.";
    }

    public String age(Patients.Patient patient) {
        return Labels.age(patient.data().birthDate(), LocalDate.now(context.clock()));
    }

    public int pages() {
        return Math.max(1, (total.get() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** The pages to offer, from 0: always as many, with the current one among them. */
    public static List<Integer> numbers(int current, int pages) {
        int shown = Math.min(NUMBERS, pages);
        int first = Math.clamp(current - shown / 2, 0, pages - shown);
        return IntStream.range(first, first + shown).boxed().toList();
    }

    public void goTo(int number) {
        if (number >= 0 && number < pages() && number != page.get()) {
            page.set(number);
            load();
        }
    }

    public void next() {
        goTo(page.get() + 1);
    }

    public void previous() {
        goTo(page.get() - 1);
    }
}
