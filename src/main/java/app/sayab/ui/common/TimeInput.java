package app.sayab.ui.common;

import java.time.LocalTime;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * A time field of a form, like {@link DateInput}: what is typed counts when the form is
 * validated, whether or not the field was left first.
 */
public final class TimeInput {

    static final String OUT_OF_RANGE = "La hora va de 00:00 a 23:59.";

    public final ObjectProperty<LocalTime> value = new SimpleObjectProperty<>();
    public final StringProperty text = new SimpleStringProperty("");
    /** What is wrong with what is typed, once it was looked at; null if nothing. */
    public final StringProperty error = new SimpleStringProperty();

    public TimeInput() {
        value.addListener((observed, old, now) -> {
            if (now != null) {
                text.set(Formats.time(now));
            } else if (TimeText.parse(text.get()) != null) {
                text.set("");
            }
        });
        text.addListener((observed, old, now) -> error.set(null));
    }

    /**
     * Reads what is typed and writes it in full. False if it is not a time, with the reason in
     * {@link #error}; the value is then empty.
     */
    public boolean commit() {
        String typed = text.get() == null ? "" : text.get().strip();
        LocalTime parsed = TimeText.parse(typed);
        value.set(parsed);
        if (parsed != null) {
            text.set(Formats.time(parsed));
        } else if (!typed.isEmpty()) {
            error.set(OUT_OF_RANGE);
        }
        return typed.isEmpty() || parsed != null;
    }

    /** What ↑ and ↓ do, on what is typed. */
    public void step(boolean later) {
        if (commit() && value.get() != null) {
            value.set(TimeText.step(value.get(), later));
        }
    }
}
