package app.sayab.ui.access;

import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.SessionController;
import java.nio.file.Files;
import java.nio.file.Path;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** The backup folder, asked for at the first start and whenever the chosen one is not there. */
public final class FolderModel {

    public final ObjectProperty<Path> folder = new SimpleObjectProperty<>();
    public final StringProperty error = new SimpleStringProperty();
    /** Where the folder dialog opens; looked up away from the interface thread. */
    public final ObjectProperty<Path> browseFrom = new SimpleObjectProperty<>();

    private final AppContext context;
    private final SessionController controller;
    private boolean working;

    public FolderModel(AppContext context, SessionController controller) {
        this.context = context;
        this.controller = controller;
        folder.set(context.folders().suggestedBackupFolder().orElse(null));
        Path suggested = folder.get();
        if (suggested != null) {
            context.worker().run(
                    () -> Files.isDirectory(suggested) ? suggested : suggested.getParent(),
                    browseFrom::set, failure -> { });
        }
    }

    public void confirm() {
        if (working) {
            return;
        }
        Path chosen = folder.get();
        if (chosen == null) {
            error.set("Elija una carpeta.");
            return;
        }
        working = true;
        error.set(null);
        context.worker().run(() -> {
            context.backups().chooseFolder(chosen);
            return null;
        }, ignored -> {
            working = false;
            controller.folderChosen();
        }, failure -> {
            working = false;
            error.set(Messages.of(failure));
        });
    }
}
