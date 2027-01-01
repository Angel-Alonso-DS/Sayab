package app.sayab.ui.common;

import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Dialogs inside the window. A separate window would stay in sight when the screen locks.
 */
public final class Overlay {

    /** A button of a question. */
    public record Choice(String text, Runnable action) {
    }

    private final StackPane layer = new StackPane();

    public Overlay() {
        layer.getStyleClass().add("velo");
        layer.setVisible(false);
    }

    public Node node() {
        return layer;
    }

    public void show(double width, Node... content) {
        VBox card = Widgets.card(content);
        card.setMaxWidth(width);
        card.setMaxHeight(VBox.USE_PREF_SIZE);
        layer.getChildren().setAll(card);
        layer.setVisible(true);
    }

    public void close() {
        layer.getChildren().clear();
        layer.setVisible(false);
    }

    /** A question; choosing any answer closes it and then runs its action. */
    public void ask(String title, String text, Choice... choices) {
        HBox buttons = Widgets.row();
        for (Choice choice : choices) {
            buttons.getChildren().add(Widgets.button(choice.text(), () -> {
                close();
                choice.action().run();
            }));
        }
        show(520, Widgets.label(title, "titulo-dialogo"), Widgets.label(text), buttons);
    }
}
