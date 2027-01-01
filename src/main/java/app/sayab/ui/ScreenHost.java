package app.sayab.ui;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

/**
 * Holds the one screen in sight. Changing screens takes the former one out of the scene, so a
 * locked window has nothing of the record in it, while a kept screen stays as it was left.
 */
public final class ScreenHost {

    private final Pane holder;
    private final Map<String, Node> kept = new HashMap<>();

    public ScreenHost(Pane holder) {
        this.holder = holder;
    }

    public void show(Node screen) {
        holder.getChildren().setAll(screen);
    }

    /** Shows the screen of that name, building it only if it is not kept already. */
    public void showKept(String name, Supplier<Node> screen) {
        show(kept.computeIfAbsent(name, ignored -> screen.get()));
    }

    /** Forgets what was kept, at the end of a session. */
    public void forget() {
        kept.clear();
    }
}
