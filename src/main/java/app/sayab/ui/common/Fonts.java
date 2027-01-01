package app.sayab.ui.common;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.logging.Logger;
import javafx.scene.text.Font;

/**
 * Nunito and Baloo 2 of the design, as static files under {@code /fonts} with their licences
 * (docs/ORIGEN.md): JavaFX does not draw bold from variable fonts.
 */
public final class Fonts {

    static final List<String> FILES = List.of("Nunito-Bold", "Nunito-ExtraBold",
            "Baloo2-Regular", "Baloo2-Medium", "Baloo2-Bold");

    private static final Logger LOG = Logger.getLogger(Fonts.class.getName());
    private static List<String> missing = List.of();

    private Fonts() {
    }

    /**
     * Before any scene is styled. A missing file does not stop the application: the system font
     * takes its place. That the package has them all is checked by the tests of the build.
     */
    static void load() {
        missing = load(FILES);
    }

    /** The files of {@code names} that could not be loaded. */
    static List<String> load(List<String> names) {
        return names.stream().filter(name -> !loaded(name)).toList();
    }

    private static boolean loaded(String name) {
        try (InputStream in = Fonts.class.getResourceAsStream("/fonts/" + name + ".ttf")) {
            return in != null && Font.loadFont(in, 14) != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** The fonts are loaded before the log can be opened: this is for when it is. */
    public static void logMissing() {
        logMissing(missing);
    }

    static void logMissing(List<String> names) {
        names.forEach(name -> LOG.warning("Font not loaded: " + name + ".ttf"));
    }
}
