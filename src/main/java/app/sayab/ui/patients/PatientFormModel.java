package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.Unsaved;
import app.sayab.ui.common.Labels;
import java.time.LocalDate;
import java.util.List;
import java.util.function.LongConsumer;
import java.util.stream.Stream;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/**
 * Registration (P-06), with all the data or with name and phone only; also completes the
 * registration of a patient that has incomplete data (RQ-02).
 */
public final class PatientFormModel implements Unsaved {

    public final BooleanProperty complete = new SimpleBooleanProperty(true);
    public final StringProperty givenNames = new SimpleStringProperty("");
    public final StringProperty paternalSurname = new SimpleStringProperty("");
    public final StringProperty maternalSurname = new SimpleStringProperty("");
    public final ObjectProperty<Patients.Sex> sex = new SimpleObjectProperty<>();
    public final ObjectProperty<LocalDate> birthDate = new SimpleObjectProperty<>();
    public final ObjectProperty<Patients.BloodGroup> bloodGroup = new SimpleObjectProperty<>();
    public final StringProperty phone = new SimpleStringProperty("");
    public final StringProperty curp = new SimpleStringProperty("");
    public final StringProperty email = new SimpleStringProperty("");
    public final StringProperty address = new SimpleStringProperty("");
    public final StringProperty error = new SimpleStringProperty();
    /** The names of the possible duplicates; while not empty, the question is open. */
    public final ObservableList<String> duplicates = FXCollections.observableArrayList();

    private final AppContext context;
    private final LongConsumer saved;
    /** The patient being completed; null when registering a new one. */
    private final Patients.Patient incomplete;
    private boolean working;
    private boolean done;

    public PatientFormModel(AppContext context, LongConsumer saved) {
        this(context, null, saved);
    }

    /** With an incomplete patient, the form starts with what is already stored. */
    public PatientFormModel(AppContext context, Patients.Patient incomplete, LongConsumer saved) {
        this.context = context;
        this.incomplete = incomplete;
        this.saved = saved;
        if (incomplete != null) {
            fill(incomplete.data());
        }
    }

    public boolean completing() {
        return incomplete != null;
    }

    private void fill(Patients.Data data) {
        givenNames.set(text(data.givenNames()));
        paternalSurname.set(text(data.paternalSurname()));
        maternalSurname.set(text(data.maternalSurname()));
        sex.set(data.sex());
        birthDate.set(data.birthDate());
        bloodGroup.set(data.bloodGroup());
        phone.set(text(data.phone()));
        curp.set(text(data.curp()));
        email.set(text(data.email()));
        address.set(text(data.address()));
    }

    private static String text(String stored) {
        return stored == null ? "" : stored;
    }

    @Override
    public boolean dirty() {
        if (incomplete != null) {
            return !done && !data().equals(incomplete.data());
        }
        return !done && (Stream.of(givenNames, paternalSurname, maternalSurname, phone, curp,
                email, address).anyMatch(field -> !field.get().isBlank())
                || sex.get() != null || birthDate.get() != null || bloodGroup.get() != null);
    }

    private Patients.Data data() {
        if (!complete.get()) {
            return new Patients.Data(givenNames.get(), null, null, null, null, null,
                    phone.get(), null, null, null);
        }
        return new Patients.Data(givenNames.get(), paternalSurname.get(), maternalSurname.get(),
                sex.get(), birthDate.get(), bloodGroup.get(), phone.get(), curp.get(),
                email.get(), address.get());
    }

    /** Warns of possible duplicates before anything is stored (RQ-06). */
    public void save() {
        if (working || done) {
            return;
        }
        working = true;
        error.set(null);
        Patients.Data data = data();
        context.worker().run(() -> {
            Patients patients = context.clinic().patients();
            return patients.possibleDuplicates(data).stream()
                    .filter(id -> incomplete == null || id != incomplete.id())
                    .map(id -> Labels.name(patients.find(id).data()))
                    .toList();
        }, found -> {
            working = false;
            if (found.isEmpty()) {
                store(data);
            } else {
                duplicates.setAll(found);
            }
        }, this::fail);
    }

    public void saveDespiteDuplicates() {
        duplicates.clear();
        store(data());
    }

    public void review() {
        duplicates.clear();
    }

    private void store(Patients.Data data) {
        if (working || done) {
            return;
        }
        working = true;
        boolean all = complete.get();
        context.worker().run(() -> {
            Patients patients = context.clinic().patients();
            if (incomplete != null) {
                return patients.complete(incomplete.id(), data);
            }
            return all ? patients.create(data)
                    : patients.createIncomplete(data.givenNames(), data.phone());
        }, result -> {
            working = false;
            done = true;
            saved.accept(result.id());
        }, this::fail);
    }

    private void fail(Throwable failure) {
        working = false;
        error.set(Messages.of(failure));
    }

    /** For tests and screens: the duplicates as they are shown. */
    public List<String> shownDuplicates() {
        return List.copyOf(duplicates);
    }
}
