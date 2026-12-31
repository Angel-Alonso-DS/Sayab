package app.sayab;

import javafx.application.Application;

/** Starts JavaFX from the class path, which needs a main class that is not an Application. */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Application.launch(SayabApp.class, args);
    }
}
