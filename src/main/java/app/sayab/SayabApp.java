package app.sayab;

import atlantafx.base.theme.PrimerLight;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** Main window. Placeholder until the P0 screens are built. */
public final class SayabApp extends Application {

    @Override
    public void start(Stage stage) {
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        stage.setTitle("Sayab");
        // Canvas size of the official design.
        stage.setScene(new Scene(new StackPane(new Label("Sayab")), 1280, 832));
        stage.show();
    }
}
