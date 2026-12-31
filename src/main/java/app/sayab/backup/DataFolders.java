package app.sayab.backup;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Where everything lives (design C5 §2). {@code data}, {@code localBackups}, {@code tmp} and
 * {@code quarantine} are siblings under {@code root}, so that moving a file or folder between
 * them stays on the same disk.
 */
public record DataFolders(Path root, Path data, Path localBackups, Path tmp, Path logs,
        Path quarantine, Optional<Path> suggestedBackupFolder) {

    /** Folder of the attached files, inside the data folder. */
    public static final String DOCUMENTS = "documents";

    /** The folders of this computer. A prototype build has its own, apart from the real ones. */
    public static DataFolders ofThisComputer(boolean prototype) {
        return resolve(System.getenv(), System.getProperty("os.name"),
                Path.of(System.getProperty("user.home")), prototype);
    }

    public static DataFolders resolve(Map<String, String> environment, String osName, Path home) {
        return resolve(environment, osName, home, false);
    }

    /**
     * {@code SAYAB_HOME}, if set, replaces the root on any system. Otherwise Windows uses
     * {@code %LOCALAPPDATA%\Sayab}, which OneDrive does not redirect, and the others follow
     * XDG.
     */
    public static DataFolders resolve(Map<String, String> environment, String osName, Path home,
            boolean prototype) {
        boolean windows = osName.toLowerCase(Locale.ROOT).startsWith("windows");
        Optional<Path> own = variable(environment, "SAYAB_HOME");
        Path root;
        Path logs;
        if (own.isPresent()) {
            root = own.get().toAbsolutePath();
            logs = root.resolve("logs");
        } else if (windows) {
            root = variable(environment, "LOCALAPPDATA")
                    .orElse(home.resolve("AppData").resolve("Local"))
                    .resolve(prototype ? "Sayab-Prototipo" : "Sayab");
            logs = root.resolve("logs");
        } else {
            // XDG ignores relative values.
            root = variable(environment, "XDG_DATA_HOME").filter(Path::isAbsolute)
                    .orElse(home.resolve(".local").resolve("share")).resolve(prototype ? "sayab-prototipo" : "sayab");
            logs = variable(environment, "XDG_STATE_HOME").filter(Path::isAbsolute)
                    .orElse(home.resolve(".local").resolve("state")).resolve(prototype ? "sayab-prototipo" : "sayab");
        }
        Optional<Path> suggested = variable(environment, "OneDrive")
                .map(oneDrive -> oneDrive
                        .resolve(prototype ? "Sayab Respaldos (prototipo)" : "Sayab Respaldos"));
        return new DataFolders(root, root.resolve("datos"), root.resolve("respaldos-locales"),
                root.resolve("tmp"), logs, root.resolve("cuarentena"), suggested);
    }

    private static Optional<Path> variable(Map<String, String> environment, String name) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(Path.of(value));
    }
}
