package app.sayab.ui.common;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.geometry.Bounds;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;

/**
 * Material Symbols, rounded and filled (Apache 2.0, docs/ORIGEN.md), read from the official files
 * under {@code /icons}. The colour comes from the style class.
 */
public final class Icons {

    public static final String HOME = "home";
    public static final String PATIENTS = "group";
    public static final String AGENDA = "calendar_clock";
    public static final String PROFILE = "account_circle";
    public static final String SETTINGS = "settings";
    public static final String LOGOUT = "logout";
    public static final String MISSED = "block";

    /** The side of the view box of the files: "0 -960 960 960". */
    private static final double VIEW_BOX = 960;
    private static final Pattern PATH = Pattern.compile("<path d=\"([^\"]+)\"");

    private Icons() {
    }

    /** At its own proportions, {@code size} being the side of the square it is drawn on. */
    public static Region of(String name, double size) {
        return of(name, size, "icono");
    }

    static Region of(String name, double size, String style) {
        SVGPath shape = new SVGPath();
        shape.setContent(path(name));
        Bounds bounds = shape.getBoundsInLocal();
        Region icon = new Region();
        icon.getStyleClass().add(style);
        // A shape of a region is moved and scaled to it: the offset of the view box goes away.
        icon.setShape(shape);
        double width = bounds.getWidth() * size / VIEW_BOX;
        double height = bounds.getHeight() * size / VIEW_BOX;
        icon.setMinSize(width, height);
        icon.setPrefSize(width, height);
        icon.setMaxSize(width, height);
        return icon;
    }

    static String path(String name) {
        String resource = "/icons/" + name + ".svg";
        try (InputStream in = Icons.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + resource);
            }
            Matcher path = PATH.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (!path.find()) {
                throw new IllegalStateException("No path in " + resource);
            }
            return path.group(1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
