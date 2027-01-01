package app.sayab.ui.common;

import javafx.animation.FadeTransition;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.css.PseudoClass;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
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
    /** Whether the last thing done was with a key, and not with the mouse. */
    private boolean byKeyboard;
    /** The control that was given the focus back with its ring. */
    private Node ringed;
    /** JavaFX only shows :focus-visible when it moves the focus itself: the sheet styles both. */
    private static final PseudoClass KEYBOARD_FOCUS = PseudoClass.getPseudoClass("foco-teclado");
    private final EventHandler<KeyEvent> keys = event -> byKeyboard = true;
    private final EventHandler<MouseEvent> clicks = event -> {
        byKeyboard = false;
        unring();
    };
    private final ChangeListener<Boolean> left = (observed, old, focused) -> {
        if (!focused) {
            unring();
        }
    };

    public Overlay() {
        layer.getStyleClass().add("velo");
        layer.setVisible(false);
        layer.setOnMouseClicked(event -> {
            if (event.getTarget() == layer && event.isStillSincePress()) {
                dismiss();
            }
        });
        layer.sceneProperty().addListener((observed, old, now) -> {
            if (old != null) {
                old.removeEventFilter(KeyEvent.KEY_PRESSED, keys);
                old.removeEventFilter(MouseEvent.MOUSE_PRESSED, clicks);
            }
            if (now != null) {
                now.addEventFilter(KeyEvent.KEY_PRESSED, keys);
                now.addEventFilter(MouseEvent.MOUSE_PRESSED, clicks);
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
                if (byKeyboard) {
                    ring(opener);
                }
            }
            opener = null;
        });
    }

    private void ring(Node node) {
        unring();
        ringed = node;
        node.pseudoClassStateChanged(KEYBOARD_FOCUS, true);
        node.focusedProperty().addListener(left);
    }

    private void unring() {
        if (ringed != null) {
            ringed.focusedProperty().removeListener(left);
            ringed.pseudoClassStateChanged(KEYBOARD_FOCUS, false);
            ringed = null;
        }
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
