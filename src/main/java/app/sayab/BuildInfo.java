package app.sayab;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/** What the build left written about itself. */
public final class BuildInfo {

    private BuildInfo() {
    }

    /** The launcher of jpackage says which version it installed; a run from Gradle has none. */
    public static String version() {
        return System.getProperty("jpackage.app-version", "desarrollo");
    }

    /** A prototype keeps its data apart and says on screen that no real patient goes in. */
    public static boolean prototype() {
        try (InputStream in = BuildInfo.class.getResourceAsStream("/sayab-build.properties")) {
            Properties properties = new Properties();
            if (in != null) {
                properties.load(in);
            }
            return Boolean.parseBoolean(properties.getProperty("prototype"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
