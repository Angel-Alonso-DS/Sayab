package app.sayab.ui;

import app.sayab.AppLog;
import app.sayab.db.ClinicData;
import app.sayab.db.Database;
import app.sayab.db.SampleData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Locale;
import java.util.logging.Handler;
import java.util.logging.Logger;
import javafx.concurrent.Task;
import javafx.stage.Stage;

/** Lifecycle of the window: unlocks the database off the JavaFX thread and shows the screens. */
public final class Workspace implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Workspace.class.getName());

    private final Path dataDirectory;
    private final Handler log;
    private volatile Database database;

    private Workspace(Path dataDirectory, Handler log) {
        this.dataDirectory = dataDirectory;
        this.log = log;
    }

    /** Shows the password screen. The data directory is {@code sayab.dataDir}. */
    public static Workspace open(Stage stage) throws IOException {
        Locale.setDefault(Formats.LOCALE);
        Path directory = Path.of(System.getProperty("sayab.dataDir",
                System.getProperty("user.home") + "/SayabPoC")).toAbsolutePath();
        Handler log = AppLog.install(directory.resolve("logs"));
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> AppLog.failure(LOG, "Unexpected error", error));
        Workspace workspace = new Workspace(directory, log);
        workspace.askPassword(stage);
        return workspace;
    }

    private void askPassword(Stage stage) {
        boolean newDatabase = !Files.exists(dataDirectory.resolve(Database.FILE_NAME));
        UnlockView[] view = new UnlockView[1];
        view[0] = new UnlockView(newDatabase, password -> unlock(stage, view[0], password));
        stage.setTitle("Sayab");
        // Below this size the agenda no longer fits. A tiling window manager may ignore it.
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setScene(Theme.scene(view[0]));
        stage.show();
    }

    private void unlock(Stage stage, UnlockView view, char[] password) {
        view.setBusy(true);
        LocalDate today = LocalDate.now();
        Task<ClinicData> load = new Task<>() {
            @Override
            protected ClinicData call() throws SQLException, IOException {
                try {
                    database = openOrCreate(password, today);
                    return ClinicData.load(database);
                } finally {
                    Arrays.fill(password, '\0');
                }
            }
        };
        load.setOnSucceeded(event -> stage.getScene()
                .setRoot(new MainView(load.getValue(), dataDirectory, today)));
        load.setOnFailed(event -> {
            AppLog.failure(LOG, "Database could not be opened", load.getException());
            view.showError("No se pudo abrir la base. Revisa la contraseña.");
        });
        new Thread(load, "database-open").start();
    }

    private Database openOrCreate(char[] password, LocalDate today)
            throws SQLException, IOException {
        Path file = dataDirectory.resolve(Database.FILE_NAME);
        if (Files.exists(file)) {
            return Database.open(file, password);
        }
        Database created = Database.create(file, password);
        try {
            SampleData.generate(created, dataDirectory, today);
        } catch (SQLException | IOException e) {
            // Without its sample data the new database is useless: start over next time.
            created.close();
            Files.delete(file);
            throw e;
        }
        return created;
    }

    @Override
    public void close() throws SQLException {
        if (database != null) {
            database.close();
        }
        AppLog.uninstall(log);
    }
}
