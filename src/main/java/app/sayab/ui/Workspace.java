package app.sayab.ui;

import app.sayab.AppLog;
import app.sayab.db.Database;
import app.sayab.db.Session;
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
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** Lifecycle of the window: unlocks the database off the JavaFX thread and shows the screens. */
public final class Workspace implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Workspace.class.getName());

    private static final String LOAD_FAILED =
            "La contraseña es correcta, pero no se pudieron leer los datos.";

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
        fitToScreen(stage);
        stage.setScene(Theme.scene(view[0]));
        stage.show();
    }

    /**
     * The agenda needs at least 1100 x 700. On smaller screens, such as 1366 x 768 at 125 %, the
     * window must not be larger than the screen, so it is maximised instead.
     */
    private static void fitToScreen(Stage stage) {
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(1100, screen.getWidth()));
        stage.setMinHeight(Math.min(700, screen.getHeight()));
        if (screen.getWidth() < Theme.WIDTH || screen.getHeight() < Theme.HEIGHT) {
            stage.setMaximized(true);
        }
    }

    private void unlock(Stage stage, UnlockView view, char[] password) {
        view.setBusy(true);
        LocalDate today = LocalDate.now();
        boolean newDatabase = !Files.exists(dataDirectory.resolve(Database.FILE_NAME));
        Task<Session> load = new Task<>() {
            @Override
            protected Session call()
                    throws SQLException, IOException, Session.DataLoadException {
                try {
                    Session session = Session.open(dataDirectory, password, today);
                    database = session.database();
                    return session;
                } finally {
                    Arrays.fill(password, '\0');
                }
            }
        };
        load.setOnSucceeded(event -> {
            try {
                stage.getScene().setRoot(
                        new MainView(load.getValue().data(), dataDirectory, today));
            } catch (RuntimeException e) {
                closeDatabase();
                AppLog.failure(LOG, "Screens could not be built", e);
                view.showError(LOAD_FAILED);
            }
        });
        load.setOnFailed(event -> {
            Throwable error = load.getException();
            AppLog.failure(LOG, "Database could not be opened", error);
            if (error instanceof Session.DataLoadException) {
                view.showError(LOAD_FAILED);
            } else if (newDatabase) {
                view.showError("No se pudo crear la base de prueba.");
            } else {
                view.showError("No se pudo abrir la base. Revisa la contraseña.");
            }
        });
        new Thread(load, "database-open").start();
    }

    private void closeDatabase() {
        if (database == null) {
            return;
        }
        try {
            database.close();
        } catch (SQLException e) {
            AppLog.failure(LOG, "Database could not be closed", e);
        }
        database = null;
    }

    @Override
    public void close() throws SQLException {
        if (database != null) {
            database.close();
        }
        AppLog.uninstall(log);
    }
}
