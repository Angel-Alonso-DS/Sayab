package app.sayab.ui.common;

import atlantafx.base.theme.PrimerLight;
import java.util.Objects;
import javafx.application.Application;
import javafx.scene.Scene;

/** AtlantaFX plus the palette and shapes of the visual guide. */
public final class Theme {

    private Theme() {
    }

    public static void apply() {
        Application.setUserAgentStylesheet(new PrimerLight().getUserAgentStylesheet());
    }

    public static void style(Scene scene) {
        scene.getStylesheets().add(stylesheet("/sayab.css"));
        if (!Fonts.load() && System.getProperty("os.name").startsWith("Linux")) {
            scene.getStylesheets().add(stylesheet("/sayab-linux.css"));
        }
    }

    private static String stylesheet(String resource) {
        return Objects.requireNonNull(Theme.class.getResource(resource), resource)
                .toExternalForm();
    }
}
