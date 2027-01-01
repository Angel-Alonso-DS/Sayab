package app.sayab.ui.common;

import java.time.Clock;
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
    /** What a screen without marks of its own says under the field; null if nothing. */
    public final StringProperty error = new SimpleStringProperty();

    /** The highest year of two digits that is of this century. */
    private final int latest;

    private DateInput(int latest) {
        this.latest = latest;
        value.addListener((observed, old, now) -> {
            if (now != null) {
                text.set(Formats.typed(now));
            } else if (parse(text.get()) != null) {
                text.set("");
            }
        });
        text.addListener((observed, old, now) -> error.set(null));
    }

    /** A date to come, as that of an appointment: 27 is 2027. */
    public static DateInput ahead() {
        return new DateInput(99);
    }

    /** A date gone by, as a birth: a year of two digits that has not come is of last century. */
    public static DateInput past(Clock clock) {
        return new DateInput(LocalDate.now(clock).getYear() % 100);
    }

    /** The date a text stands for in this field; null if none. */
    public LocalDate parse(String typed) {
        return DateText.parse(typed, latest);
    }

    /**
     * Reads what is typed and writes it in full. False if it is not a date; the value is then
     * empty.
     */
    public boolean commit() {
        String typed = text.get() == null ? "" : text.get().strip();
        LocalDate parsed = parse(typed);
        value.set(parsed);
        if (parsed != null) {
            text.set(Formats.typed(parsed));
        }
        return typed.isEmpty() || parsed != null;
    }
}
