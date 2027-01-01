package app.sayab.ui.common;

import app.sayab.clinic.Appointments;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ObservableBooleanValue;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.collections.SetChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/** The few controls the screens are made of. */
public final class Widgets {

    private Widgets() {
    }

    public static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().addAll(styles);
        return label;
    }

    /** Hidden while the value is empty. */
    public static Label bound(ObservableValue<String> value, String... styles) {
        Label label = label("", styles);
        label.textProperty().bind(value.map(text -> text).orElse(""));
        label.visibleProperty().bind(label.textProperty().isNotEmpty());
        label.managedProperty().bind(label.visibleProperty());
        return label;
    }

    public static Button button(String text, Runnable action, String... styles) {
        Button button = new Button(text);
        button.getStyleClass().addAll(styles);
        button.setOnAction(event -> action.run());
        button.setMinWidth(Button.USE_PREF_SIZE);
        return button;
    }

    /** The main action of a screen: Enter fires it, and it waits while something runs. */
    public static Button primary(String text, Runnable action, ObservableBooleanValue busy) {
        Button button = button(text, action, "primario");
        button.setDefaultButton(true);
        button.disableProperty().bind(busy);
        return button;
    }

    public static TextField field(StringProperty value) {
        TextField field = new TextField();
        field.textProperty().bindBidirectional(value);
        return field;
    }

    public static PasswordField secret(StringProperty value) {
        PasswordField field = new PasswordField();
        field.textProperty().bindBidirectional(value);
        return field;
    }

    public static VBox titled(String title, Node control) {
        return new VBox(4, label(title, "secundario"), control);
    }

    public static VBox column(Node... children) {
        return new VBox(12, children);
    }

    public static HBox row(Node... children) {
        HBox row = new HBox(10, children);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    public static VBox card(Node... children) {
        VBox card = new VBox(12, children);
        card.getStyleClass().add("tarjeta");
        return card;
    }

    public static ScrollPane scroll(Node content) {
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        return scroll;
    }

    /** A page that may not fit, with room so that the scroll bar does not lie over it. */
    public static ScrollPane page(Region content) {
        content.getStyleClass().add("pagina-con-barra");
        return scroll(content);
    }

    /** A card in the middle of the window, for the screens without a menu. */
    public static Node centered(double width, Node... children) {
        VBox card = card(label("Sayab", "marca"));
        card.getChildren().addAll(children);
        card.setMaxWidth(width);
        card.setMaxHeight(VBox.USE_PREF_SIZE);
        VBox around = new VBox(card);
        around.setAlignment(Pos.CENTER);
        around.setStyle("-fx-padding: 24px;");
        ScrollPane scroll = scroll(around);
        scroll.setFitToHeight(true);
        return scroll;
    }

    /** The state of an appointment in a list: colour, and an icon for who did not come. */
    public static Node state(Appointments.Status status) {
        // A Label and not a Text: it is laid out like the other cells of its row.
        Label text = new Label(Labels.status(status));
        text.getStyleClass().add(StatusStyle.text(status));
        text.setMinWidth(Label.USE_PREF_SIZE);
        return status == Appointments.Status.MISSED ? row(missedIcon(), text) : row(text);
    }

    /** A crossed circle. */
    public static Node missedIcon() {
        return Icons.of(Icons.MISSED, 14, "icono-ausente");
    }

    public static <T> ComboBox<T> choice(List<T> values, ObjectProperty<T> value,
            Function<T, String> text) {
        // A copy that can be asked for the null of an empty box.
        ComboBox<T> box = new ComboBox<>(FXCollections.observableArrayList(values));
        box.setConverter(new StringConverter<T>() {
            @Override
            public String toString(T item) {
                return item == null ? "" : text.apply(item);
            }

            @Override
            public T fromString(String typed) {
                return null;
            }
        });
        box.valueProperty().bindBidirectional(value);
        return box;
    }

    /** A time typed as 0930; ↑ and ↓ move it by ten minutes. */
    public static TextField time(TimeInput input) {
        TextField field = new TextField();
        field.setPromptText("hh:mm");
        field.setPrefColumnCount(5);
        field.getStyleClass().add("hora");
        // The colon is put in as digits are added; taking away is left as it is.
        field.setTextFormatter(new TextFormatter<String>(change -> {
            if (!change.isAdded()) {
                return change;
            }
            String proposed = change.getControlNewText();
            String shown = TimeText.typed(proposed);
            if (shown == null) {
                return null;
            }
            if (!shown.equals(proposed)) {
                change.setText(shown);
                change.setRange(0, change.getControlText().length());
                change.selectRange(shown.length(), shown.length());
            }
            return change;
        }));
        field.textProperty().bindBidirectional(input.text);
        field.focusedProperty().addListener((observed, old, focused) -> {
            if (!focused) {
                input.commit();
            }
        });
        field.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.UP || event.getCode() == KeyCode.DOWN) {
                input.step(event.getCode() == KeyCode.UP);
                field.end();
                event.consume();
            }
        });
        Runnable mark = () -> {
            field.getStyleClass().remove("hora-mal");
            if (input.error.get() != null) {
                field.getStyleClass().add("hora-mal");
            }
        };
        input.error.addListener((observed, old, now) -> mark.run());
        mark.run();
        return field;
    }

    /** Accepts a date typed as 5/3/1980; the model reads it when the form is validated. */
    public static DatePicker date(DateInput input) {
        DatePicker picker = new DatePicker();
        picker.setConverter(new StringConverter<LocalDate>() {
            @Override
            public String toString(LocalDate date) {
                return Formats.typed(date);
            }

            @Override
            public LocalDate fromString(String text) {
                return Formats.parseDate(text);
            }
        });
        picker.setPromptText("dd/mm/aaaa");
        picker.valueProperty().bindBidirectional(input.value);
        picker.getEditor().textProperty().bindBidirectional(input.text);
        return picker;
    }

    /** A field of a form that may be found wanting: red border and the reason under it. */
    public static <E> VBox checked(String title, Node control, ObservableSet<E> invalid, E field,
            String message) {
        Label reason = label(message, "error");
        VBox box = titled(title, control);
        box.getChildren().add(reason);
        Runnable mark = () -> {
            boolean wrong = invalid.contains(field);
            control.getStyleClass().remove("con-error");
            if (wrong) {
                control.getStyleClass().add("con-error");
            }
            reason.setVisible(wrong);
            reason.setManaged(wrong);
        };
        invalid.addListener((SetChangeListener<E>) change -> mark.run());
        mark.run();
        return box;
    }
}
