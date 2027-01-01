package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.Unsaved;
import app.sayab.ui.common.DateInput;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.LongConsumer;
import java.util.stream.Stream;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.ObservableSet;

/**
 * Registration (P-06), with all the data or with name and phone only; also completes the
 * registration of a patient that has incomplete data (RQ-02).
 */
public final class PatientFormModel implements Unsaved {

    /** What may be missing or wrong. */
    public enum Field { GIVEN_NAMES, PHONE, SURNAME, SEX, BIRTH_DATE, BLOOD_GROUP }

    public final BooleanProperty complete = new SimpleBooleanProperty(true);
    public final StringProperty givenNames = new SimpleStringProperty("");
    public final StringProperty paternalSurname = new SimpleStringProperty("");
    public final StringProperty maternalSurname = new SimpleStringProperty("");
    public final ObjectProperty<Patients.Sex> sex = new SimpleObjectProperty<>();
    public final DateInput birth;
    public final ObjectProperty<LocalDate> birthDate;
    public final ObjectProperty<Patients.BloodGroup> bloodGroup = new SimpleObjectProperty<>();
    public final StringProperty phone = new SimpleStringProperty("");
    public final StringProperty curp = new SimpleStringProperty("");
    public final StringProperty email = new SimpleStringProperty("");
    public final StringProperty address = new SimpleStringProperty("");
    public final StringProperty error = new SimpleStringProperty();
    public final ObservableSet<Field> invalid = FXCollections.observableSet();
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
        this.birth = DateInput.past(context.clock());
        this.birthDate = birth.value;
        this.incomplete = incomplete;
        this.saved = saved;
        if (incomplete != null) {
            fill(incomplete.data());
        }
        // A mark goes away as soon as the field is touched again.
        unmarkOnChange(givenNames, Field.GIVEN_NAMES);
        unmarkOnChange(phone, Field.PHONE);
        unmarkOnChange(paternalSurname, Field.SURNAME);
        unmarkOnChange(maternalSurname, Field.SURNAME);
        unmarkOnChange(sex, Field.SEX);
        unmarkOnChange(birth.text, Field.BIRTH_DATE);
        unmarkOnChange(bloodGroup, Field.BLOOD_GROUP);
    }

    private void unmarkOnChange(ObservableValue<?> value, Field field) {
        value.addListener((observed, old, now) -> invalid.remove(field));
    }

    // Marks and names only what is missing. False if the form cannot be saved yet.
    private boolean validate() {
        boolean all = complete.get();
        boolean badDate = all && !birth.commit();
        Map<Field, String> missing = new LinkedHashMap<>();
        if (givenNames.get().isBlank()) {
            missing.put(Field.GIVEN_NAMES, "nombre");
        }
        if (phone.get().isBlank()) {
            missing.put(Field.PHONE, "teléfono");
        }
        if (all) {
            if (paternalSurname.get().isBlank() && maternalSurname.get().isBlank()) {
                missing.put(Field.SURNAME, "un apellido");
            }
            if (sex.get() == null) {
                missing.put(Field.SEX, "sexo");
            }
            if (birthDate.get() == null && !badDate) {
                missing.put(Field.BIRTH_DATE, "fecha de nacimiento");
            }
            if (bloodGroup.get() == null) {
                missing.put(Field.BLOOD_GROUP, "tipo de sangre");
            }
        }
        invalid.clear();
        invalid.addAll(missing.keySet());
        StringJoiner message = new StringJoiner(" ");
        if (!missing.isEmpty()) {
            message.add("Falta: " + String.join(", ", missing.values()) + ".");
        }
        if (badDate) {
            invalid.add(Field.BIRTH_DATE);
            message.add("La fecha de nacimiento no es válida. Escríbala como dd/mm/aaaa.");
        }
        if (message.length() > 0) {
            error.set(message.toString());
        }
        return invalid.isEmpty();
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
            return !done && (!data().equals(incomplete.data())
                    || !birth.text.get().equals(Formats.typed(incomplete.data().birthDate())));
        }
        return !done && (Stream.of(givenNames, paternalSurname, maternalSurname, phone, curp,
                email, address, birth.text).anyMatch(field -> !field.get().isBlank())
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
        error.set(null);
        if (!validate()) {
            return;
        }
        working = true;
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
