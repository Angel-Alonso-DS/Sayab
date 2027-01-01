package app.sayab.ui.common;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * Dialogs inside the window. A separate window would stay in sight when the screen locks.
 *
 * <p>Esc and a click outside close a notice; what they do to a form is up to it, and a
 * confirmation ignores them (design §6).
 */
public final class Overlay {

    /** A button of a question. */
    public record Choice(String text, Runnable action) {
    }

    /** The answer that changes nothing: it stands out. */
    private static final String BACK = "Volver";

    private final StackPane layer = new StackPane();
    private final FadeTransition fade = new FadeTransition(Duration.millis(120), layer);
    private Runnable dismissal;
    /** What had the focus when the first dialog of those in sight was opened. */
    private Node opener;

    public Overlay() {
        layer.getStyleClass().add("velo");
        layer.setVisible(false);
        layer.setOnMouseClicked(event -> {
            if (event.getTarget() == layer && event.isStillSincePress()) {
                dismiss();
            }
        });
        fade.setFromValue(0);
        fade.setToValue(1);
    }

    public Node node() {
        return layer;
    }

    /** With a null {@code dismiss} only its own buttons close it. */
    public void show(double width, Runnable dismiss, Node... content) {
        VBox card = Widgets.card(content);
        card.setMaxWidth(width);
        card.setMaxHeight(VBox.USE_PREF_SIZE);
        dismissal = dismiss;
        // A question that gives way to the form it was about keeps the opener of the form.
        if (!layer.isVisible() && opener == null && layer.getScene() != null) {
            opener = layer.getScene().getFocusOwner();
        }
        layer.getChildren().setAll(card);
        if (!layer.isVisible()) {
            layer.setVisible(true);
            if (!Platform.getPreferences().isReducedMotion()) {
                fade.playFromStart();
            }
        }
    }

    /** What Esc and a click outside do. */
    public void dismiss() {
        if (layer.isVisible() && dismissal != null) {
            dismissal.run();
        }
    }

    public void close() {
        fade.stop();
        layer.setOpacity(1);
        dismissal = null;
        layer.getChildren().clear();
        layer.setVisible(false);
        // Later: another dialog may open in its place, and the page is not back until then.
        Platform.runLater(() -> {
            if (layer.isVisible() || opener == null) {
                return;
            }
            if (opener.getScene() != null && opener.getScene() == layer.getScene()
                    && !opener.isDisabled()) {
                opener.requestFocus();
            }
            opener = null;
        });
    }

    /**
     * A question; choosing any answer closes it and then runs its action. With a single answer
     * it is a notice.
     */
    public void ask(String title, String text, Choice... choices) {
        HBox buttons = Widgets.row();
        buttons.setAlignment(Pos.CENTER_RIGHT);
        for (Choice choice : choices) {
            var button = Widgets.button(choice.text(), () -> {
                close();
                choice.action().run();
            });
            if (choices.length == 1 || BACK.equals(choice.text())) {
                button.getStyleClass().add("primario");
            }
            buttons.getChildren().add(button);
        }
        Runnable notice = choices.length > 1 ? null : () -> {
            close();
            choices[0].action().run();
        };
        show(520, notice, Widgets.label(title, "titulo-dialogo"), Widgets.label(text), buttons);
    }

    /** Before losing what was typed in a dialog. */
    public void askToDiscard(Runnable keep, Runnable discard) {
        ask("¿Descartar los cambios?", "Lo que escribió no se ha guardado.",
                new Choice(BACK, keep), new Choice("Descartar", discard));
    }
}
