package app.sayab.ui.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import javafx.scene.text.Font;

/**
 * Nunito and Baloo 2 of the design, as static files under {@code /fonts}: JavaFX does not draw
 * bold from variable fonts. Without the files the system font is used.
 */
public final class Fonts {

    static final List<String> FILES = List.of("Nunito-Bold", "Nunito-ExtraBold",
            "Baloo2-Regular", "Baloo2-Medium", "Baloo2-Bold");

    private Fonts() {
    }

    static String resource(String name) {
        return "/fonts/" + name + ".ttf";
    }

    /** False if any of them is missing or cannot be read. */
    static boolean load() {
        boolean all = true;
        for (String name : FILES) {
            try (InputStream in = Fonts.class.getResourceAsStream(resource(name))) {
                all &= in != null && Font.loadFont(in, 14) != null;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return all;
    }
}
