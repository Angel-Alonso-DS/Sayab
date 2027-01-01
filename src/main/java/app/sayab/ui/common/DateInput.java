package app.sayab.ui.common;

import java.time.LocalDate;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * A date field of a form: what is typed and the date it stands for. What was typed counts when
 * the form is validated, whether or not the field was left first.
 */
public final class DateInput {

    public final ObjectProperty<LocalDate> value = new SimpleObjectProperty<>();
    public final StringProperty text = new SimpleStringProperty("");

    public DateInput() {
        value.addListener((observed, old, now) -> {
            if (now != null) {
                text.set(Formats.typed(now));
            } else if (Formats.parseDate(text.get()) != null) {
                text.set("");
            }
        });
    }

    /** Reads what is typed. False if it is not a date; the value is then empty. */
    public boolean commit() {
        String typed = text.get() == null ? "" : text.get().strip();
        LocalDate parsed = Formats.parseDate(typed);
        value.set(parsed);
        return typed.isEmpty() || parsed != null;
    }
}
