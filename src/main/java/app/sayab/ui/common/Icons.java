package app.sayab.ui.common;

import javafx.geometry.Bounds;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;

/**
 * The filled icons of the menu, drawn on a square of 24 after Material Icons (Apache 2.0). The
 * colour comes from the style class {@code icono}.
 */
public final class Icons {

    public static final String HOME = "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z";

    public static final String PATIENTS = "M12 12.75c1.63 0 3.07.39 4.24.9 1.08.48 1.76 1.56"
            + " 1.76 2.73V18H6v-1.61c0-1.18.68-2.26 1.76-2.73 1.17-.52 2.61-.91 4.24-.91z"
            + "M4 13c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm1.13 1.1c-.37-.06-.74-.1-1.13-.1"
            + "-.99 0-1.93.21-2.78.58C.48 14.9 0 15.62 0 16.43V18h4.5v-1.61c0-.83.23-1.61.63-2.29z"
            + "M20 13c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm4 3.43c0-.81-.48-1.53-1.22-1.85"
            + "-.85-.37-1.79-.58-2.78-.58-.39 0-.76.04-1.13.1.4.68.63 1.46.63 2.29V18H24v-1.57z"
            + "M12 6c1.66 0 3 1.34 3 3s-1.34 3-3 3-3-1.34-3-3 1.34-3 3-3z";

    public static final String AGENDA = "M19 3h-1V1h-2v2H8V1H6v2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2"
            + " 2 2h6v-2H5V8h14v3h2V5c0-1.1-.9-2-2-2zM17 12c-2.76 0-5 2.24-5 5s2.24 5 5 5 5-2.24"
            + " 5-5-2.24-5-5-5zm1.65 7.35L16.5 17.2V14h1v2.79l1.85 1.85-.7.71z";

    public static final String PROFILE = "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10"
            + "S17.52 2 12 2zm0 3c1.66 0 3 1.34 3 3s-1.34 3-3 3-3-1.34-3-3 1.34-3 3-3zm0 14.2"
            + "c-2.5 0-4.71-1.28-6-3.22.03-1.99 4-3.08 6-3.08 1.99 0 5.97 1.09 6 3.08-1.29 1.94"
            + "-3.5 3.22-6 3.22z";

    public static final String SETTINGS = "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07"
            + "-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96"
            + "c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17"
            + "-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87"
            + "c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18"
            + ".14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36"
            + " 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62"
            + "-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58z"
            + "M12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6"
            + " 3.6z";

    public static final String LOGOUT = "M17 7l-1.41 1.41L18.17 11H8v2h10.17l-2.58 2.58L17 17"
            + "l5-5zM4 5h8V3H4c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h8v-2H4V5z";

    private Icons() {
    }

    /** At its own proportions, {@code size} being the side of the square it is drawn on. */
    public static Region of(String path, double size) {
        SVGPath shape = new SVGPath();
        shape.setContent(path);
        Bounds bounds = shape.getBoundsInLocal();
        Region icon = new Region();
        icon.getStyleClass().add("icono");
        icon.setShape(shape);
        double scale = size / 24;
        icon.setMinSize(bounds.getWidth() * scale, bounds.getHeight() * scale);
        icon.setPrefSize(bounds.getWidth() * scale, bounds.getHeight() * scale);
        icon.setMaxSize(bounds.getWidth() * scale, bounds.getHeight() * scale);
        return icon;
    }
}
