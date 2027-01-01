package app.sayab.ui;

import app.sayab.TestData;
import app.sayab.ThreadGuard;
import app.sayab.backup.DataFolders;
import app.sayab.ui.common.Theme;
import app.sayab.ui.common.WindowFit;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.geometry.Orientation;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListCell;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.text.FontSmoothingType;
import javafx.scene.text.Text;
import javafx.stage.Stage;

/**
 * Drives the real window, on a JavaFX without a screen: the same shell, views and worker as the
 * application, with made-up data under a folder of its own.
 */
final class UiDriver implements AutoCloseable {

    final TestClock clock = new TestClock();
    final DataFolders folders;
    final List<Throwable> uncaught = new ArrayList<>();
    Shell shell;
    private Worker worker;
    private AppContext context;

    /** False where there is no screen to start JavaFX on. */
    static boolean startToolkit() {
        try {
            CountDownLatch started = new CountDownLatch(1);
            Platform.startup(started::countDown);
            Platform.setImplicitExit(false);
            return started.await(30, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            return true;
        } catch (UnsupportedOperationException noScreen) {
            return false;
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A window of exactly that size, which {@link WindowFit#of} does not give on a screen where
     * the design fits: there it restores to 1280 x 832.
     */
    static WindowFit window(double width, double height) {
        return new WindowFit(true, 0, 0, width, height, WindowFit.MIN_WIDTH, WindowFit.MIN_HEIGHT);
    }

    UiDriver(Path temporary, double width, double height) {
        this(temporary, WindowFit.of(0, 0, width, height), false);
    }

    UiDriver(Path temporary, WindowFit fit, boolean prototype) {
        this.folders = ModelTestBase.foldersAt(temporary.resolve("sayab"),
                temporary.resolve("Sayab Respaldos"));
        fx(() -> {
            Thread.currentThread().setUncaughtExceptionHandler(
                    (thread, error) -> uncaught.add(error));
            ThreadGuard.forbid(Platform::isFxApplicationThread);
            Theme.apply();
            worker = new Worker(Platform::runLater);
            context = new AppContext(worker, folders, clock);
            shell = new Shell(new Stage(), context, prototype, fit);
            shell.show();
            // The tests and the pictures are of a window of the size given, not of the screen
            // there is none of.
            ((Stage) shell.scene().getWindow()).setMaximized(false);
            shell.begin();
            return null;
        });
        settle();
    }

    static <T> T fx(Callable<T> task) {
        FutureTask<T> future = new FutureTask<>(task);
        Platform.runLater(future);
        try {
            return future.get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    void run(Runnable action) {
        fx(() -> {
            action.run();
            return null;
        });
        settle();
    }

    /** Until the worker is idle and the scene has been laid out. */
    void settle() {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        int quiet = 0;
        while (quiet < 3) {
            boolean busy = fx(() -> {
                shell.scene().getRoot().applyCss();
                shell.scene().getRoot().layout();
                return worker.busy();
            });
            quiet = busy ? 0 : quiet + 1;
            if (System.nanoTime() > deadline) {
                throw new AssertionError("The worker did not finish");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    <T> T onWorker(Callable<T> task) {
        var result = new FutureTask<>(task);
        fx(() -> {
            worker.run(() -> {
                result.run();
                return null;
            }, ignored -> { }, error -> { });
            return null;
        });
        try {
            T value = result.get(60, TimeUnit.SECONDS);
            settle();
            return value;
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static void collect(Node node, List<Node> into) {
        if (!node.isVisible()) {
            return;
        }
        into.add(node);
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, into));
        }
    }

    private List<Node> nodes() {
        List<Node> nodes = new ArrayList<>();
        collect(shell.scene().getRoot(), nodes);
        return nodes;
    }

    /** Everything written on the window. */
    String text() {
        return fx(() -> {
            StringBuilder text = new StringBuilder();
            for (Node node : nodes()) {
                switch (node) {
                    case Text shown -> text.append(shown.getText()).append('\n');
                    case Labeled labeled -> text.append(labeled.getText()).append('\n');
                    case TextInputControl input -> text.append(input.getText()).append('\n');
                    default -> { }
                }
            }
            return text.toString();
        });
    }

    void click(String button) {
        fx(() -> {
            nodes().stream()
                    .filter(node -> node instanceof Button b && button.equals(b.getText()))
                    .map(Button.class::cast)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No button " + button))
                    .fire();
            return null;
        });
        settle();
    }

    void choose(String option) {
        fx(() -> {
            nodes().stream()
                    .filter(node -> node instanceof javafx.scene.control.RadioButton r
                            && option.equals(r.getText()))
                    .map(javafx.scene.control.RadioButton.class::cast)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No option " + option))
                    .fire();
            return null;
        });
        settle();
    }

    /** A click at a point of the first node with that style class, in its own coordinates. */
    void clickOn(String styleClass, int index, double x, double y) {
        fx(() -> {
            Node node = nodes().stream()
                    .filter(one -> one.getStyleClass().contains(styleClass))
                    .skip(index)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No " + styleClass));
            var at = node.localToScene(x, y);
            node.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, at.getX(), at.getY(), 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, false, false, false,
                    false, false, true, null));
            return null;
        });
        settle();
    }

    /** Whether any node with that style class reacts to dragging. */
    boolean draggable(String styleClass) {
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains(styleClass))
                .anyMatch(node -> node.getOnMouseDragged() != null
                        || node.getOnDragDetected() != null));
    }

    /** Esc, as it would come from the keyboard. */
    void escape() {
        fx(() -> {
            shell.scene().getRoot().fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "",
                    KeyCode.ESCAPE, false, false, false, false));
            return null;
        });
        settle();
    }

    /** A click on the dimmed part around a dialog. */
    void clickOutside() {
        clickOn("velo", 0, 2, 2);
    }

    boolean disabled(String button) {
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof Button b && button.equals(b.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No button " + button))
                .isDisabled());
    }

    /** Wrong passwords on the login screen until it asks to wait. */
    void failUntilAskedToWait() {
        for (int i = 0; i < 10 && !text().contains("Demasiados intentos"); i++) {
            type(1, "contraseña equivocada");
            click("Entrar");
        }
    }

    /** The texts of the lines of each appointment of the grid, and of its tooltip. */
    List<List<String>> blocks() {
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains("cita"))
                .map(node -> {
                    List<String> texts = new ArrayList<>();
                    ((Parent) node).getChildrenUnmodifiable().stream()
                            .filter(Labeled.class::isInstance)
                            .forEach(line -> texts.add(((Labeled) line).getText()));
                    node.getProperties().values().stream()
                            .filter(Tooltip.class::isInstance)
                            .forEach(tip -> texts.add(((Tooltip) tip).getText()));
                    return texts;
                })
                .toList());
    }

    /** The name of the font of each text in sight, by what it says. */
    Map<String, String> fonts() {
        return fx(() -> {
            Map<String, String> fonts = new LinkedHashMap<>();
            for (Node node : nodes()) {
                if (node instanceof Text shown && !shown.getText().isBlank()) {
                    fonts.put(shown.getText(), shown.getFont().getName());
                }
            }
            return fonts;
        });
    }

    /**
     * The texts in sight, those of fields and tables too, smoothed otherwise than they should:
     * the titles in gray, everything else for an LCD.
     */
    List<String> wronglySmoothed() {
        var titles = List.of("marca", "titulo", "titulo-dialogo", "seccion");
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof Text shown && shown.getFontSmoothingType()
                        != (shown.getParent().getStyleClass().stream().anyMatch(titles::contains)
                                ? FontSmoothingType.GRAY : FontSmoothingType.LCD))
                .map(node -> node.getParent().getClass().getSimpleName() + " "
                        + ((Text) node).getText())
                .toList());
    }

    /** The texts in sight smoothed in gray. */
    List<String> inGray() {
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof Text shown
                        && shown.getFontSmoothingType() == FontSmoothingType.GRAY)
                .map(node -> ((Text) node).getText())
                .toList());
    }

    /**
     * The buttons, fields and combos in sight whose top padding is not 2 px over the bottom one. A
     * link has none: it lines up with the text around it.
     */
    List<String> unbalanced() {
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof ButtonBase && !(node instanceof RadioButton)
                        && !(node instanceof CheckBox)
                        || node instanceof TextField
                        || node instanceof ListCell<?> && node.getParent() instanceof ComboBox<?>)
                .filter(node -> !node.getStyleClass().contains("enlace"))
                .map(Region.class::cast)
                .filter(region -> region.getPadding().getTop()
                        - region.getPadding().getBottom() != 2)
                .map(region -> region.getStyleClass() + " " + region.getPadding())
                .toList());
    }

    /** The heights of the rows of the tables in sight. */
    Set<Double> rowHeights() {
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof TableRow<?>)
                .map(node -> ((TableRow<?>) node).getHeight())
                .collect(Collectors.toSet()));
    }

    /** How far below the top of the agenda each appointment starts, and how tall it is. */
    List<double[]> blocksBelowTheTop() {
        settle();
        return fx(() -> {
            ScrollPane scroll = (ScrollPane) nodes().stream()
                    .filter(node -> node.getStyleClass().contains("desplazable"))
                    .findFirst().orElseThrow();
            double top = scroll.getVvalue() * (scroll.getContent().getLayoutBounds().getHeight()
                    - scroll.getViewportBounds().getHeight());
            return nodes().stream()
                    .filter(node -> node.getStyleClass().contains("cita"))
                    .map(node -> new double[] {node.getLayoutY() - top,
                        ((Region) node).getHeight()})
                    .toList();
        });
    }

    /** The labels and buttons in sight that had to cut what they say, outside the agenda. */
    List<String> cut() {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof Labeled
                        && !node.getStyleClass().contains("texto-cita"))
                .map(Labeled.class::cast)
                .filter(labeled -> labeled.getText() != null && !labeled.getText().isEmpty())
                .filter(labeled -> labeled.getChildrenUnmodifiable().stream()
                        .anyMatch(child -> child instanceof Text shown
                                && !shown.getText().replace("\n", "")
                                        .equals(labeled.getText().replace("\n", ""))
                                && shown.getText().contains(labeled.getEllipsisString())))
                .map(Labeled::getText)
                .toList());
    }

    /**
     * Where the brand and each entry of the side menu are drawn after each of several single
     * layout passes, the first one after clicking {@code button}; none when it is null.
     */
    List<List<Double>> menuPositions(String button, int passes) {
        settle();
        return fx(() -> {
            if (button != null) {
                nodes().stream()
                        .filter(node -> node instanceof Button b && button.equals(b.getText()))
                        .map(Button.class::cast)
                        .findFirst().orElseThrow().fire();
            }
            List<List<Double>> seen = new ArrayList<>();
            for (int i = 0; i < passes; i++) {
                shell.scene().getRoot().applyCss();
                shell.scene().getRoot().layout();
                seen.add(nodes().stream()
                        .filter(node -> node.getStyleClass().contains("marca")
                                || node instanceof Button && inMenu(node))
                        .map(node -> node.localToScene(node.getLayoutBounds()).getMinY())
                        .toList());
            }
            return seen;
        });
    }

    /** The space each entry of the menu takes, border and padding included, in every state. */
    Set<String> menuEntryShapes() {
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof Button && inMenu(node))
                .map(Button.class::cast)
                .flatMap(button -> java.util.stream.Stream
                        .of("", "hover", "pressed", "armed", "focused", "focus-visible")
                        .map(state -> {
                            var pseudo = state.isEmpty() ? null
                                    : javafx.css.PseudoClass.getPseudoClass(state);
                            if (!state.isEmpty()) {
                                button.pseudoClassStateChanged(pseudo, true);
                            }
                            button.applyCss();
                            String shape = button.getInsets() + " " + button.prefHeight(-1);
                            if (!state.isEmpty()) {
                                button.pseudoClassStateChanged(pseudo, false);
                            }
                            button.applyCss();
                            return shape;
                        }))
                .collect(Collectors.toSet()));
    }

    private static boolean inMenu(Node node) {
        for (Node parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent.getStyleClass().contains("menu")) {
                return true;
            }
        }
        return false;
    }

    /** How much taller the page is than what is seen of it; 0 or less when all of it fits. */
    double overflow() {
        settle();
        return fx(() -> {
            ScrollPane page = (ScrollPane) nodes().stream()
                    .filter(node -> node instanceof ScrollPane scroll
                            && scroll.getContent().getStyleClass().contains("pagina-con-barra"))
                    .findFirst().orElseThrow();
            return page.getContent().getLayoutBounds().getHeight()
                    - page.getViewportBounds().getHeight();
        });
    }

    /** The sizes of the fonts written on the indicator cards of Home. */
    Set<Double> cardFontSizes() {
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains("indicadora"))
                .flatMap(card -> card.lookupAll(".text").stream())
                .filter(node -> node instanceof Text shown && !shown.getText().isEmpty())
                .map(node -> ((Text) node).getFont().getSize())
                .collect(Collectors.toSet()));
    }

    /** Where each of the nodes in sight with that style class is in the window. */
    List<Bounds> allBoundsOf(String styleClass) {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains(styleClass))
                .map(node -> node.localToScene(node.getLayoutBounds()))
                .toList());
    }

    /**
     * Each table in sight, from the top: its height, its rows and whether it has to scroll to show
     * them all.
     */
    List<TableSize> tables() {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof TableView<?>)
                .map(node -> (TableView<?>) node)
                .map(table -> new TableSize(table.getHeight(), table.getItems().size(),
                        table.lookupAll(".scroll-bar").stream()
                                .anyMatch(bar -> bar instanceof ScrollBar scroll
                                        && scroll.getOrientation() == Orientation.VERTICAL
                                        && scroll.isVisible())))
                .toList());
    }

    record TableSize(double height, int rows, boolean scrolls) {
    }

    /** The bounds in the window of the first node in sight with that style class. */
    Bounds boundsOf(String styleClass) {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains(styleClass))
                .map(node -> node.localToScene(node.getLayoutBounds()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + styleClass)));
    }

    /** A press of the mouse on the first node in sight with that style class. */
    void press(String styleClass) {
        fx(() -> {
            nodes().stream()
                    .filter(node -> node.getStyleClass().contains(styleClass))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No " + styleClass))
                    .fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0,
                            MouseButton.PRIMARY, 1, false, false, false, false, true, false,
                            false, false, false, true, null));
            return null;
        });
        settle();
    }

    /** The baselines of the texts of each row of the tables in sight. */
    List<List<Double>> rowBaselines() {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof TableRow<?> row && !row.isEmpty())
                .map(row -> {
                    List<Node> inside = new ArrayList<>();
                    collect(row, inside);
                    return inside.stream()
                            .filter(node -> node instanceof Text shown
                                    && !shown.getText().isBlank())
                            .map(node -> node.localToScene(0, 0).getY())
                            .toList();
                })
                .toList());
    }

    /** The smaller side of each arrow of the calendar and of the pages in sight. */
    List<Double> arrowSides() {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains("flecha")
                        || node.getStyleClass().contains("flecha-pagina"))
                .map(Region.class::cast)
                .map(region -> Math.min(region.getWidth(), region.getHeight()))
                .toList());
    }

    /** The headers of the columns in sight of the first table. */
    List<String> columns() {
        settle();
        return fx(() -> nodes().stream()
                .filter(node -> node instanceof javafx.scene.control.TableView<?>)
                .map(node -> (javafx.scene.control.TableView<?>) node)
                .findFirst().orElseThrow()
                .getVisibleLeafColumns().stream()
                .map(column -> column.getText())
                .toList());
    }

    /** Picks an item of the first combo box in sight. */
    void select(int index) {
        fx(() -> {
            nodes().stream()
                    .filter(ComboBox.class::isInstance)
                    .map(ComboBox.class::cast)
                    .findFirst().orElseThrow()
                    .getSelectionModel().select(index);
            return null;
        });
        settle();
    }

    /** Writes a time in the time field, as pasted. */
    void time(java.time.LocalTime time) {
        timeField(field -> {
            field.selectAll();
            field.replaceSelection("%02d%02d".formatted(time.getHour(), time.getMinute()));
        });
    }

    /** Types into the time field one key at a time, over what it says; focus stays on it. */
    void typeTime(String keys) {
        timeField(field -> {
            field.requestFocus();
            field.selectAll();
            for (char key : keys.toCharArray()) {
                field.replaceSelection(String.valueOf(key));
            }
        });
    }

    /** ↑ or ↓ on the time field. */
    void pressOnTime(KeyCode key) {
        timeField(field -> field.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, false,
                false, false, false)));
    }

    String timeShown() {
        String[] shown = new String[1];
        timeField(field -> shown[0] = field.getText());
        return shown[0];
    }

    void leaveTheTimeField() {
        timeField(field -> {
            field.requestFocus();
            nodes().stream().filter(node -> node instanceof Button && !node.isDisabled())
                    .findFirst().orElseThrow().requestFocus();
        });
    }

    private void timeField(java.util.function.Consumer<TextField> action) {
        fx(() -> {
            action.accept(nodes().stream()
                    .filter(node -> node.getStyleClass().contains("hora"))
                    .map(TextField.class::cast)
                    .findFirst().orElseThrow(() -> new AssertionError("No time field")));
            return null;
        });
        settle();
    }

    long count(String styleClass) {
        return fx(() -> nodes().stream()
                .filter(node -> node.getStyleClass().contains(styleClass))
                .count());
    }

    /** Writes in the n-th text box of the window, from 0. */
    void type(int box, String value) {
        fx(() -> {
            nodes().stream()
                    .filter(TextInputControl.class::isInstance)
                    .map(TextInputControl.class::cast)
                    .skip(box)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("No text box " + box))
                    .setText(value);
            return null;
        });
        settle();
    }

    SessionController.State state() {
        return fx(() -> shell.controller().state());
    }

    /** The first start, up to the screen with the recovery code. */
    String firstStartUpToCode(String username, String password) {
        click("Empezar desde cero");
        type(0, TestData.DOCTOR_NAME);
        type(1, TestData.DOCTOR_LICENCE);
        click("Continuar");
        type(0, username);
        type(1, password);
        type(2, password);
        click("Continuar");
        return text().lines()
                .filter(line -> line.matches("([0-9A-Z]{5}-){4}[0-9A-Z]{5}"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No code on screen"));
    }

    void confirmCode(String code) {
        click("Ya lo anoté");
        String[] groups = code.split("-");
        String screen = text();
        int box = 0;
        for (var match : java.util.regex.Pattern.compile("Escriba el grupo (\\d)")
                .matcher(screen).results().map(found -> found.group(1)).distinct().toList()) {
            type(box++, groups[Integer.parseInt(match) - 1]);
        }
        click("Confirmar");
    }

    /** Patients and appointments around the date of the test clock, all made up. */
    void fillWithMadeUpData() {
        fillWithMadeUpData("Paciente");
    }

    void fillWithMadeUpData(String givenNames) {
        onWorker(() -> {
            var patients = context.clinic().patients();
            var appointments = context.clinic().appointments();
            String[] surnames = {"Ejemplo", "Ficticia", "Muestra", "Prueba", "Demostración",
                "Simulada", "Ensayo", "Modelo", "Borrador", "Supuesta", "Inventada", "Patrón"};
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < surnames.length; i++) {
                ids.add(patients.create(new app.sayab.clinic.Patients.Data(givenNames,
                        surnames[i], "Prueba", app.sayab.clinic.Patients.Sex.F,
                        java.time.LocalDate.of(1960 + i * 3, i + 1, i + 3),
                        app.sayab.clinic.Patients.BloodGroup.UNKNOWN,
                        "555-000-%04d".formatted(i + 1), null, null,
                        "Calle Ficticia " + (i + 1))).id());
            }
            LocalDateTime monday = TestData.TODAY.minusDays(2).atStartOfDay();
            appointments.schedule(ids.get(0), monday.withHour(9));
            appointments.schedule(ids.get(1), monday.plusDays(1).withHour(11));
            long done = appointments.schedule(ids.get(2), monday.plusDays(2).withHour(8));
            appointments.markDone(done);
            long missed = appointments.schedule(ids.get(3), monday.plusDays(2).withHour(9));
            appointments.markMissed(missed);
            long cancelled = appointments.schedule(ids.get(4), monday.plusDays(2).withHour(10));
            appointments.cancel(cancelled);
            appointments.schedule(ids.get(5), monday.plusDays(2).withHour(10));
            appointments.schedule(ids.get(6), monday.plusDays(2).withHour(12).withMinute(30));
            appointments.schedule(ids.get(7), monday.plusDays(3).withHour(16));
            appointments.schedule(ids.get(8), monday.plusDays(4).withHour(9).withMinute(30));
            context.clinic().notes().start(ids.get(0));
            return null;
        });
    }

    long onWorkerCreateIncomplete(String name, String phone) {
        return onWorker(() -> context.clinic().patients().createIncomplete(name, phone).id());
    }

    /** Seven more appointments after the five of the sample day: twelve in all. */
    void fillTheDay() {
        long patient = patientId("Ejemplo");
        onWorker(() -> {
            var appointments = context.clinic().appointments();
            for (int i = 0; i < 7; i++) {
                appointments.schedule(patient,
                        TestData.TODAY.atTime(14, 0).plusHours(i));
            }
            return null;
        });
    }

    /**
     * Four days without a backup in the folder, which stopped being one, and twelve appointments
     * on the day it then is: what Home shows with its notice of a late backup.
     */
    void leaveTheBackupLate(String password) {
        long patient = patientId("Ejemplo");
        onWorker(() -> {
            var day = TestData.TODAY.plusDays(4);
            for (int i = 0; i < 12; i++) {
                context.clinic().appointments().schedule(patient, day.atTime(8 + i, 0));
            }
            return null;
        });
        Path folder = folders.suggestedBackupFolder().orElseThrow();
        try {
            try (var files = Files.walk(folder)) {
                files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
            }
            Files.writeString(folder, "not a folder");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        clock.advance(Duration.ofDays(4));
        run(() -> shell.controller().tick());
        type(0, password);
        click("Desbloquear");
    }

    /** Keys as the platform delivers them: those held first, released in the opposite order. */
    void keys(KeyCode... pressed) {
        fx(() -> {
            var robot = new javafx.scene.robot.Robot();
            for (KeyCode key : pressed) {
                robot.keyPress(key);
            }
            for (int i = pressed.length - 1; i >= 0; i--) {
                robot.keyRelease(pressed[i]);
            }
            return null;
        });
        settle();
        settle();
    }

    /** The first node in sight that passes, on the interface thread. */
    <T extends Node> T first(Class<T> type, java.util.function.Predicate<T> which) {
        return fx(() -> nodes().stream()
                .filter(type::isInstance).map(type::cast)
                .filter(which)
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + type.getSimpleName())));
    }

    void focus(Node node) {
        run(() -> {
            shell.scene().getWindow().requestFocus();
            node.requestFocus();
        });
    }

    Node focusOwner() {
        settle();
        return fx(() -> shell.scene().getFocusOwner());
    }

    AppContext contextForTests() {
        return context;
    }

    long patientId(String text) {
        return onWorker(() -> context.clinic().patients()
                .search(text, app.sayab.clinic.Patients.Filter.ACTIVE, 0, 1)
                .patients().getFirst().id());
    }

    long appointmentId(int index) {
        return onWorker(() -> context.clinic().appointments().today().get(index).id());
    }

    @Override
    public void close() {
        fx(() -> {
            worker.run(() -> {
                shell.controller().abandon();
                return null;
            }, ignored -> { }, error -> { });
            return null;
        });
        settle();
        fx(() -> {
            shell.scene().getWindow().hide();
            return null;
        });
        worker.close();
        fx(() -> {
            ThreadGuard.allowAll();
            return null;
        });
    }
}
