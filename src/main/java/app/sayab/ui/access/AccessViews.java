package app.sayab.ui.access;

import app.sayab.BuildInfo;
import app.sayab.backup.Restore;
import app.sayab.ui.SessionController;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.Widgets;
import java.io.File;
import java.nio.file.Path;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableBooleanValue;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;

/** The screens without a menu: first start, login, folder, lock and closing. */
public final class AccessViews {

    private AccessViews() {
    }

    public static Node firstStart(FirstStartModel model, ObservableBooleanValue busy,
            Window window) {
        VBox body = new VBox(12);
        Runnable show = () -> {
            switch (model.step.get()) {
                case CHOICE -> body.getChildren().setAll(
                        Widgets.label("Bienvenida a Sayab", "titulo"),
                        Widgets.label("Es la primera vez que se abre en esta computadora."),
                        Widgets.row(Widgets.button("Empezar desde cero", model::fromScratch,
                                "primario"),
                                Widgets.button("Restaurar un respaldo", model::restoreBackup)));
                case DOCTOR -> body.getChildren().setAll(
                        Widgets.label("Sus datos", "titulo"),
                        Widgets.titled("Nombre completo", Widgets.field(model.doctorName)),
                        Widgets.titled("Cédula profesional", Widgets.field(model.licence)),
                        Widgets.row(Widgets.button("Atrás", model::back),
                                Widgets.primary("Continuar", model::doctorDone, busy)));
                case ACCOUNT -> body.getChildren().setAll(
                        Widgets.label("Usuario y contraseña", "titulo"),
                        Widgets.titled("Usuario", Widgets.field(model.username)),
                        Widgets.titled("Contraseña", Widgets.secret(model.password)),
                        Widgets.bound(model.passwordHint, "secundario"),
                        Widgets.titled("Repita la contraseña", Widgets.secret(model.repeat)),
                        Widgets.row(Widgets.button("Atrás", model::back),
                                Widgets.primary("Continuar", model::accountDone, busy)));
                case CODE -> body.getChildren().setAll(
                        Widgets.label("Código de recuperación", "titulo"),
                        Widgets.label("Anótelo en papel y guárdelo. Es la única forma de entrar"
                                + " si olvida la contraseña. Al terminar esta configuración ya no"
                                + " se vuelve a mostrar."),
                        Widgets.bound(model.code, "codigo"),
                        Widgets.row(Widgets.button("Atrás", model::back),
                                Widgets.primary("Ya lo anoté", model::codeNoted, busy)));
                case CONFIRM -> body.getChildren().setAll(
                        Widgets.label("Código de recuperación", "titulo"),
                        Widgets.label("Escriba estos dos grupos de su copia."),
                        Widgets.titled("Escriba el grupo " + model.askedGroups().get(0),
                                Widgets.field(model.firstGroup)),
                        Widgets.titled("Escriba el grupo " + model.askedGroups().get(1),
                                Widgets.field(model.secondGroup)),
                        Widgets.row(Widgets.button("Atrás", model::back),
                                Widgets.primary("Confirmar", model::codeDone, busy)));
                case RESTORE -> body.getChildren().setAll(restore(model, busy, window),
                        Widgets.bound(model.progress, "secundario"));
                case MISSING -> body.getChildren().setAll(missing(model, busy));
            }
            body.getChildren().add(Widgets.bound(model.error, "error"));
        };
        model.step.addListener((observed, old, now) -> show.run());
        show.run();
        return Widgets.centered(600, body);
    }

    private static Node restore(FirstStartModel model, ObservableBooleanValue busy,
            Window window) {
        ComboBox<Restore.Available> found = new ComboBox<>(model.backups);
        found.setMaxWidth(Double.MAX_VALUE);
        Widgets.dropdown(found);
        found.setPromptText("Respaldos encontrados en OneDrive");
        found.setConverter(new StringConverter<Restore.Available>() {
            @Override
            public String toString(Restore.Available backup) {
                return backup == null ? "" : Formats.date(backup.created().toLocalDate()) + " "
                        + Formats.time(backup.created());
            }

            @Override
            public Restore.Available fromString(String text) {
                return null;
            }
        });
        found.valueProperty().addListener((observed, old, now) -> {
            if (now != null) {
                model.backupFile.set(now.file());
            }
        });
        model.backupFile.addListener((observed, old, now) -> model.backups.stream()
                .filter(backup -> backup.file().equals(now))
                .findFirst()
                .ifPresent(found::setValue));
        CheckBox byCode = new CheckBox("Usar el código de recuperación");
        byCode.selectedProperty().bindBidirectional(model.withCode);
        VBox newPassword = Widgets.column(
                Widgets.titled("Contraseña nueva", Widgets.secret(model.password)),
                Widgets.titled("Repita la contraseña nueva", Widgets.secret(model.repeat)));
        newPassword.visibleProperty().bind(model.withCode);
        newPassword.managedProperty().bind(model.withCode);
        return Widgets.column(
                Widgets.label("Restaurar un respaldo", "titulo"),
                found,
                Widgets.row(Widgets.button("Elegir otro archivo…", () -> {
                    FileChooser chooser = new FileChooser();
                    chooser.getExtensionFilters().add(
                            new FileChooser.ExtensionFilter("Respaldos", "*.sayabbak"));
                    Path from = model.browseFrom.get();
                    if (from != null) {
                        chooser.setInitialDirectory(from.toFile());
                    }
                    File file = chooser.showOpenDialog(window);
                    if (file != null) {
                        model.backupFile.set(file.toPath());
                    }
                })),
                Widgets.bound(model.backupFile.map(Path::getFileName).map(Path::toString),
                        "secundario"),
                byCode,
                Widgets.titled("Contraseña de ese respaldo o código de recuperación",
                        Widgets.secret(model.secret)),
                newPassword,
                Widgets.row(Widgets.button("Atrás", model::back),
                        Widgets.primary("Restaurar", model::restore, busy)));
    }

    // Shown before anything is replaced; going on does not lose what is here (D-054).
    private static Node missing(FirstStartModel model, ObservableBooleanValue busy) {
        int count = model.missing.size();
        VBox names = new VBox(4);
        model.missing.forEach(one -> {
            var line = Widgets.label(one.document() + " — " + Labels.name(one.patient()));
            names.getChildren().add(line);
        });
        ScrollPane scroll = new ScrollPane(names);
        scroll.setFitToWidth(true);
        scroll.setPrefViewportHeight(220);
        var explanation = Widgets.label((count == 1
                ? "1 documento no está o no se pudo verificar."
                : Formats.number(count) + " documentos no están o no se pudieron verificar.")
                + " Puede continuar sin " + (count == 1 ? "él" : "ellos")
                + ", o volver y restaurar cuando la carpeta «documentos» esté completa junto al"
                + " respaldo.");
        return new VBox(12,
                Widgets.label("Faltan documentos", "titulo"), explanation, scroll,
                Widgets.row(Widgets.button("Volver", model::cancelRestore),
                        Widgets.primary("Continuar", model::finishRestore, busy)));
    }

    public static Node login(LoginModel model, ObservableBooleanValue busy) {
        VBox body = new VBox(12);
        Runnable show = () -> {
            if (model.recovering.get()) {
                body.getChildren().setAll(
                        Widgets.label("Recuperar el acceso", "titulo"),
                        Widgets.titled("Código de recuperación", Widgets.field(model.code)),
                        Widgets.titled("Contraseña nueva", Widgets.secret(model.newPassword)),
                        Widgets.titled("Repita la contraseña nueva",
                                Widgets.secret(model.repeat)),
                        Widgets.row(Widgets.button("Atrás", model::back),
                                Widgets.primary("Entrar", model::recover,
                                        waitingOr(model, busy))));
            } else {
                PasswordField password = Widgets.secret(model.password);
                body.getChildren().setAll(
                        Widgets.label("Iniciar sesión", "titulo"),
                        Widgets.titled("Usuario", Widgets.field(model.username)),
                        Widgets.titled("Contraseña", password),
                        Widgets.row(Widgets.primary("Entrar", model::login,
                                waitingOr(model, busy)),
                                Widgets.button("¿Olvidó su contraseña?", model::forgot)));
                password.sceneProperty().addListener((observed, old, now) -> {
                    if (now != null) {
                        javafx.application.Platform.runLater(password::requestFocus);
                    }
                });
            }
            body.getChildren().addAll(Widgets.bound(model.waiting, "error"),
                    Widgets.bound(model.error, "error"));
            if (!model.recovering.get()) {
                body.getChildren().add(
                        Widgets.label("Versión " + BuildInfo.version(), "secundario"));
            }
        };
        model.recovering.addListener((observed, old, now) -> show.run());
        show.run();
        return Widgets.centered(460, body);
    }

    private static ObservableBooleanValue waitingOr(LoginModel model,
            ObservableBooleanValue busy) {
        return Bindings.or(busy, model.waiting.isNotEmpty());
    }

    public static Node folder(FolderModel model, ObservableBooleanValue busy, Window window) {
        return Widgets.centered(600,
                Widgets.label("Carpeta de respaldo", "titulo"),
                Widgets.label("Sayab guardará aquí una copia cifrada al cerrar. Conviene que sea"
                        + " una carpeta de OneDrive."),
                Widgets.bound(model.folder.map(Path::toString), "secundario"),
                Widgets.row(Widgets.button("Elegir carpeta…", () -> {
                    DirectoryChooser chooser = new DirectoryChooser();
                    Path from = model.browseFrom.get();
                    if (from != null) {
                        chooser.setInitialDirectory(from.toFile());
                    }
                    File chosen = chooser.showDialog(window);
                    if (chosen != null) {
                        model.folder.set(chosen.toPath());
                        model.browseFrom.set(chosen.toPath());
                    }
                }), Widgets.primary("Usar esta carpeta", model::confirm, busy)),
                Widgets.bound(model.error, "error"));
    }

    /** Nothing of the record: a password box and what is going on. */
    public static Node lock(SessionController controller) {
        PasswordField password = new PasswordField();
        Runnable unlock = () -> {
            char[] typed = password.getText().toCharArray();
            password.clear();
            controller.unlock(typed);
        };
        password.sceneProperty().addListener((observed, old, now) -> {
            if (now != null) {
                javafx.application.Platform.runLater(password::requestFocus);
            }
        });
        var waiting = controller.unlockingProperty().and(controller.backingUpProperty());
        var message = Widgets.label("Terminando el respaldo…", "secundario");
        message.visibleProperty().bind(waiting);
        message.managedProperty().bind(waiting);
        ProgressIndicator progress = new ProgressIndicator();
        progress.setMaxSize(32, 32);
        progress.visibleProperty().bind(controller.unlockingProperty());
        progress.managedProperty().bind(controller.unlockingProperty());
        return Widgets.centered(420,
                Widgets.label("Sayab está bloqueado", "titulo"),
                Widgets.titled("Contraseña", password),
                Widgets.row(Widgets.primary("Desbloquear", unlock,
                        Bindings.or(controller.unlockingProperty(),
                                controller.unlockWaitProperty().isNotEmpty())), progress),
                message,
                Widgets.bound(controller.backupProgressProperty(), "secundario"),
                Widgets.bound(controller.unlockWaitProperty(), "error"),
                Widgets.bound(controller.unlockErrorProperty(), "error"));
    }

    public static Node closing(SessionController controller) {
        ProgressIndicator progress = new ProgressIndicator();
        progress.visibleProperty().bind(controller.closeProblemProperty().isNull());
        progress.managedProperty().bind(progress.visibleProperty());
        var working = Widgets.label("Haciendo el respaldo…", "subtitulo");
        working.visibleProperty().bind(progress.visibleProperty());
        working.managedProperty().bind(progress.visibleProperty());
        var copied = Widgets.bound(controller.backupProgressProperty(), "secundario");
        var choices = Widgets.row(
                Widgets.button("Volver", controller::cancelClose),
                Widgets.button("Cerrar de todos modos", controller::closeAnyway));
        choices.visibleProperty().bind(controller.closeProblemProperty().isNotNull());
        choices.managedProperty().bind(choices.visibleProperty());
        return Widgets.centered(520, working, progress, copied,
                Widgets.bound(controller.closeProblemProperty(), "error"), choices);
    }
}
