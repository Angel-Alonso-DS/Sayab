package app.sayab;

import javafx.application.Application;

/**
 * Entry point. It does not extend {@link Application} so that JavaFX can be loaded from the
 * class path.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(SayabApp.class, args);
    }
}
