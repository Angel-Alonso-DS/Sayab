package app.sayab;

import app.sayab.backup.DataFolders;
import app.sayab.ui.AppContext;
import app.sayab.ui.InstanceLock;
import app.sayab.ui.Shell;
import app.sayab.ui.common.Fonts;
import app.sayab.ui.Worker;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Theme;
import app.sayab.ui.common.WindowFit;
import java.io.IOException;
import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Stage;

/** The desktop application. */
public final class SayabApp extends Application {

    private static final Logger LOG = Logger.getLogger(SayabApp.class.getName());

    private Worker worker;
    private InstanceLock lock;

    @Override
    public void start(Stage stage) {
        // An error on screen or in a task must not print a message that may carry data.
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, error) -> AppLog.failure(LOG, "Uncaught error", error));
        Locale.setDefault(Formats.LOCALE);
        boolean prototype = BuildInfo.prototype();
        DataFolders folders = DataFolders.ofThisComputer(prototype);
        worker = new Worker(Platform::runLater);
        ThreadGuard.forbid(Platform::isFxApplicationThread);
        AppContext context = new AppContext(worker, folders, Clock.systemDefaultZone());
        Theme.apply();
        Rectangle2D usable = Screen.getPrimary().getVisualBounds();
        Shell shell = new Shell(stage, context, prototype,
                WindowFit.of(usable.getMinX(), usable.getMinY(),
                        usable.getWidth(), usable.getHeight()));
        shell.show();
        worker.run(() -> {
            Optional<InstanceLock> acquired = InstanceLock.acquire(folders.root());
            if (acquired.isPresent()) {
                AppLog.install(folders.logs());
                Fonts.logMissing();
            }
            return acquired;
        }, acquired -> {
            if (acquired.isPresent()) {
                lock = acquired.get();
                shell.begin();
            } else {
                shell.stopWith("Sayab ya está abierto en esta computadora.");
            }
        }, error -> shell.stopWith("Sayab no puede usar su carpeta de datos."));
    }

    @Override
    public void stop() throws IOException {
        worker.close();
        if (lock != null) {
            lock.close();
        }
    }
}
