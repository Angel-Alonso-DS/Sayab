package app.sayab.ui;

import app.sayab.db.ClinicData;
import app.sayab.db.Database;
import app.sayab.db.SampleData;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.Locale;
import java.util.stream.Stream;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import javafx.util.Duration;
import javax.imageio.ImageIO;

/**
 * Development tool, run with {@code ./gradlew screenshots}. Renders each screen off screen at
 * the design size, so that the images do not depend on the window manager. With the argument
 * {@code --live <screen>} it shows that screen in a real window instead.
 */
public final class Screenshots {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private Screenshots() {
    }

    public static void main(String[] args) {
        Application.launch(App.class, args);
    }

    public static final class App extends Application {

        private final Deque<Runnable> steps = new ArrayDeque<>();
        private Path output;

        @Override
        public void start(Stage stage) throws Exception {
            Locale.setDefault(Formats.LOCALE);
            Path directory = Path.of("build/screenshots-data").toAbsolutePath();
            delete(directory);
            Files.createDirectories(directory);
            char[] password = "solo-capturas".toCharArray();
            ClinicData data;
            try (Database database =
                    Database.create(directory.resolve(Database.FILE_NAME), password)) {
                SampleData.generate(database, directory, TODAY);
                data = ClinicData.load(database);
            }
            MainView main = new MainView(data, directory, TODAY);

            var arguments = getParameters().getRaw();
            if (arguments.getFirst().equals("--live")) {
                main.show(MainView.Screen.valueOf(arguments.get(1)));
                stage.setTitle("Sayab");
                stage.setScene(Theme.scene(main));
                // With --fixed, tiling window managers float the window at the design size.
                stage.setResizable(!arguments.contains("--fixed"));
                stage.show();
                return;
            }

            output = Path.of(arguments.getFirst()).toAbsolutePath();
            Files.createDirectories(output);
            Platform.setImplicitExit(false);
            Scene unlock = Theme.scene(new UnlockView(false, value -> { }));
            Scene scene = Theme.scene(main);
            steps.add(() -> capture(unlock, "01-acceso.png"));
            steps.add(() -> capture(scene, "02-agenda-semana.png"));
            steps.add(() -> {
                ((AgendaView) main.show(MainView.Screen.AGENDA)).show(true);
                capture(scene, "03-agenda-dia.png");
            });
            steps.add(() -> {
                main.show(MainView.Screen.PATIENT);
                capture(scene, "04-ficha-paciente.png");
            });
            // Logical size left to the window on 1366 x 768 at 125 %, taking away an estimated
            // 48 px of taskbar and 31 px of title bar. A prediction, not a Windows capture.
            Scene small = Theme.scene(new MainView(data, directory, TODAY), 1093, 535);
            steps.add(() -> capture(small, "08-prediccion-1366x768-125.png"));
            steps.add(() -> {
                DocumentView view = (DocumentView) main.show(MainView.Screen.DOCUMENT);
                view.finishedProperty().addListener((value, before, after) ->
                        capture(scene, "05-visor-pdf.png"));
            });
            next();
        }

        private void next() {
            if (steps.isEmpty()) {
                Platform.exit();
            } else {
                steps.removeFirst().run();
            }
        }

        /** Waits for the layout passes that the calendar schedules, then takes the picture. */
        private void capture(Scene scene, String name) {
            Parent root = scene.getRoot();
            root.applyCss();
            root.layout();
            PauseTransition pause = new PauseTransition(Duration.millis(700));
            pause.setOnFinished(event -> {
                scene.snapshot(null);
                try {
                    File file = output.resolve(name).toFile();
                    ImageIO.write(SwingFXUtils.fromFXImage(scene.snapshot(null), null),
                            "png", file);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
                next();
            });
            pause.play();
        }

        private static void delete(Path root) throws IOException {
            if (!Files.exists(root)) {
                return;
            }
            try (Stream<Path> paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }
}
