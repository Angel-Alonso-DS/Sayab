package app.sayab.ui;

import atlantafx.base.theme.PrimerLight;
import java.util.Objects;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;

/** AtlantaFX plus the palette and shapes of docs/GUIA_VISUAL.md. */
final class Theme {

    /** Canvas of the official design. */
    static final double WIDTH = 1280;
    static final double HEIGHT = 832;

    private Theme() {
    }

    static Scene scene(Parent root) {
        return scene(root, WIDTH, HEIGHT);
    }

    static Scene scene(Parent root, double width, double height) {
        boolean linux = System.getProperty("os.name").startsWith("Linux");
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
        Scene scene = new Scene(root, width, height);
        scene.getStylesheets().add(stylesheet("/theme.css"));
        if (linux) {
            scene.getStylesheets().add(stylesheet("/theme-linux.css"));
        }
        return scene;
    }

    private static String stylesheet(String resource) {
        return Objects.requireNonNull(Theme.class.getResource(resource), resource)
                .toExternalForm();
    }
}
