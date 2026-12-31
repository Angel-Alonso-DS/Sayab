package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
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

    public final StringProperty query = new SimpleStringProperty("");
    public final ObjectProperty<Patients.Filter> filter =
            new SimpleObjectProperty<>(Patients.Filter.ACTIVE);
    public final IntegerProperty page = new SimpleIntegerProperty();
    public final IntegerProperty total = new SimpleIntegerProperty();
    public final ObservableList<Patients.Patient> rows = FXCollections.observableArrayList();
    public final StringProperty error = new SimpleStringProperty();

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

    public void load() {
        String text = query.get();
        Patients.Filter wanted = filter.get();
        int number = page.get();
        int search = ++latest;
        context.worker().run(
                () -> context.clinic().patients().search(text, wanted, number, PAGE_SIZE),
                found -> {
                    // A later search has already been asked for.
                    if (search == latest) {
                        rows.setAll(found.patients());
                        total.set(found.total());
                        error.set(null);
                    }
                }, failure -> error.set(Messages.of(failure)));
    }

    public int pages() {
        return Math.max(1, (total.get() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    public void next() {
        if (page.get() + 1 < pages()) {
            page.set(page.get() + 1);
            load();
        }
    }

    public void previous() {
        if (page.get() > 0) {
            page.set(page.get() - 1);
            load();
        }
    }
}
