package app.sayab;

import app.sayab.ui.Workspace;
import javafx.application.Application;
import javafx.stage.Stage;

/** JavaFX application. The window content lives in {@code app.sayab.ui}. */
public final class SayabApp extends Application {

    private Workspace workspace;

    @Override
    public void start(Stage stage) throws Exception {
        workspace = Workspace.open(stage);
    }

    @Override
    public void stop() throws Exception {
        if (workspace != null) {
            workspace.close();
        }
    }
}
