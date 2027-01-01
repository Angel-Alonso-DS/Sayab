package app.sayab.ui;

import app.sayab.ui.access.AccessViews;
import app.sayab.ui.access.FirstStartModel;
import app.sayab.ui.access.FolderModel;
import app.sayab.ui.access.LoginModel;
import app.sayab.ui.common.Theme;
import app.sayab.ui.common.Widgets;
import app.sayab.ui.common.WindowFit;
import java.security.SecureRandom;
import java.util.ArrayList;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/** The window: it puts in sight the screen of the state of the session. */
public final class Shell {

    private final Stage stage;
    private final AppContext context;
    private final SessionController controller;
    private final StackPane holder = new StackPane();
    private final ScreenHost host = new ScreenHost(holder);
    private final app.sayab.ui.common.Overlay global = new app.sayab.ui.common.Overlay();
    private final Scene scene;
    private MainView main;
    private LoginModel login;
    private boolean started;

    public Shell(Stage stage, AppContext context, boolean prototype, WindowFit fit) {
        this.stage = stage;
        this.context = context;
        this.controller = new SessionController(context);
        VBox page = new VBox();
        if (prototype) {
            Label banner = Widgets.label("Prototipo: no capture pacientes reales",
                    "franja-prototipo");
            banner.setMaxWidth(Double.MAX_VALUE);
            page.getChildren().add(banner);
        }
        page.getChildren().add(holder);
        VBox.setVgrow(holder, Priority.ALWAYS);
        page.disableProperty().bind(global.node().visibleProperty());
        this.scene = new Scene(new StackPane(page, global.node()), fit.width(), fit.height());
        Theme.style(scene);
        stage.setTitle(prototype ? "Sayab (prototipo)" : "Sayab");
        stage.setScene(scene);
        // Where it goes when restored; it opens maximized.
        stage.setX(fit.x());
        stage.setY(fit.y());
        stage.setWidth(fit.width());
        stage.setHeight(fit.height());
        stage.setMinWidth(fit.minWidth());
        stage.setMinHeight(fit.minHeight());
        stage.setMaximized(true);
        if (!fit.fits()) {
            global.ask("Pantalla pequeña", "Esta pantalla es pequeña para Sayab y algunas partes"
                    + " pueden no verse. Para verlas, reduzca la escala en la Configuración de"
                    + " Windows, en Pantalla.",
                    new app.sayab.ui.common.Overlay.Choice("Entendido", () -> { }));
        }
    }

    public SessionController controller() {
        return controller;
    }

    public Scene scene() {
        return scene;
    }

    /** The main view while there is a session, for the screenshot tool. */
    public MainView main() {
        return main;
    }

    public void show() {
        host.show(Widgets.centered(400, Widgets.label("Abriendo Sayab…", "subtitulo"),
                new ProgressIndicator()));
        stage.setOnCloseRequest(event -> {
            event.consume();
            if (started) {
                controller.requestExit();
            } else {
                Platform.exit();
            }
        });
        stage.show();
    }

    /** Once this instance has the data folder to itself. */
    public void begin() {
        started = true;
        controller.stateProperty().addListener((observed, old, now) -> display(now));
        controller.startProblemProperty().addListener(
                (observed, old, now) -> stopWith(now));
        controller.discardQuestionProperty().addListener((observed, old, now) -> {
            if (now) {
                global.ask("Hay datos sin guardar", "Si cierra ahora se pierden.",
                        new app.sayab.ui.common.Overlay.Choice("Volver",
                                controller::keepEditing),
                        new app.sayab.ui.common.Overlay.Choice("Descartar y cerrar",
                                controller::discardAndClose));
            }
        });
        scene.addEventFilter(KeyEvent.ANY, this::activity);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, this::activity);
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, this::activity);
        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, this::activity);
        scene.addEventFilter(ScrollEvent.ANY, this::activity);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::escape);
        Timeline second = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            controller.tick();
            if (login != null) {
                login.tick();
            }
            if (main != null && controller.state() == SessionController.State.OPEN) {
                main.tick();
            }
        }));
        second.setCycleCount(Animation.INDEFINITE);
        second.play();
        // A running animation is kept by JavaFX, and with it the window and all it shows.
        stage.setOnHidden(event -> second.stop());
        controller.start();
    }

    public void stopWith(String message) {
        host.show(Widgets.centered(460, Widgets.label(message, "subtitulo"),
                Widgets.button("Salir", Platform::exit)));
        started = false;
    }

    private void activity(javafx.event.Event event) {
        boolean wasLocked = controller.state() == SessionController.State.LOCKED;
        controller.activity();
        // What would have gone to the record just locked goes nowhere.
        if (!wasLocked && controller.state() == SessionController.State.LOCKED) {
            event.consume();
        }
    }

    // Esc closes the dialog in sight, whatever has the focus. An open list or calendar is a
    // window of its own that gets the key first, and closes alone.
    private void escape(KeyEvent event) {
        if (event.getCode() != KeyCode.ESCAPE) {
            return;
        }
        if (global.node().isVisible()) {
            global.dismiss();
            event.consume();
        } else if (main != null && controller.state() == SessionController.State.OPEN
                && main.overlay().node().isVisible()) {
            main.overlay().dismiss();
            event.consume();
        }
    }

    private void display(SessionController.State state) {
        login = null;
        var busy = context.worker().busyProperty();
        switch (state) {
            case FIRST_START -> host.show(AccessViews.firstStart(
                    new FirstStartModel(context, controller, new SecureRandom()), busy, stage));
            case LOGIN -> {
                main = null;
                host.forget();
                login = new LoginModel(context, controller);
                host.show(AccessViews.login(login, busy));
                login.load();
            }
            case FOLDER -> host.showKept("folder", () -> AccessViews.folder(
                    new FolderModel(context, controller), busy, stage));
            case OPEN -> host.showKept("main", this::buildMain);
            case LOCKED -> {
                // Calendars, lists and menus are windows of their own.
                for (Window window : new ArrayList<>(Window.getWindows())) {
                    if (window != stage) {
                        window.hide();
                    }
                }
                host.show(AccessViews.lock(controller));
            }
            case CLOSING -> host.show(AccessViews.closing(controller));
            case EXITED -> Platform.exit();
            case STARTING -> { }
        }
    }

    private Node buildMain() {
        main = new MainView(context, controller);
        return main.node();
    }
}
