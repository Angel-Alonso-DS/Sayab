package app.sayab.ui;

import app.sayab.ui.common.WindowFit;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.stream.Stream;
import javafx.embed.swing.SwingFXUtils;
import javax.imageio.ImageIO;

/** Renders every screen to PNG files, with made-up data and without a screen. */
public final class Screenshots {

    private final Path output;
    private final UiDriver ui;
    private final String size;

    private Screenshots(Path output, UiDriver ui, String size) {
        this.output = output;
        this.ui = ui;
        this.size = size;
    }

    public static void main(String[] args) {
        // Always ends the process: the JavaFX thread would keep a failed run waiting.
        int status = 1;
        try {
            render(Files.createDirectories(Path.of(args[0])));
            status = 0;
        } catch (Throwable e) {
            e.printStackTrace();
        } finally {
            System.exit(status);
        }
    }

    private static void render(Path output) throws IOException {
        if (!UiDriver.startToolkit()) {
            throw new IllegalStateException("JavaFX did not start");
        }
        for (int[] window : new int[][] {{1280, 832}, {1280, 672}}) {
            try (UiDriver ui = new UiDriver(workspace(), window[0], window[1])) {
                new Screenshots(output, ui, window[0] + "x" + window[1]).walk();
            }
        }
        // The client area of a maximized window at 100 % and 150 %, as the prototype shows it.
        for (int[] screen : new int[][] {{1366, 689}, {1280, 641}}) {
            try (UiDriver ui = new UiDriver(workspace(),
                    WindowFit.of(0, 0, screen[0], screen[1]), true)) {
                new Screenshots(output, ui, screen[0] + "x" + screen[1]).commonScreens();
            }
        }
        // Maximized on 1920 x 1080 at 100 %.
        try (UiDriver ui = new UiDriver(workspace(),
                UiDriver.window(1920, 1009), true)) {
            new Screenshots(output, ui, "1920x1009").home();
        }
        try (UiDriver ui = new UiDriver(workspace(),
                WindowFit.of(0, 0, 1280, 672), true)) {
            new Screenshots(output, ui, "1280x672").shot("00-prototipo");
        }
    }

    // Relative, so that no path of this computer ends up in a picture.
    private static Path workspace() throws IOException {
        Path temporary = Path.of("build", "capturas");
        if (Files.exists(temporary)) {
            delete(temporary);
        }
        return Files.createDirectories(temporary);
    }

    private void shot(String name) throws IOException {
        ui.settle();
        // Longer than the fade of a dialog.
        try {
            Thread.sleep(200);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        BufferedImage image = UiDriver.fx(() -> SwingFXUtils.fromFXImage(
                ui.shell.scene().snapshot(null), null));
        ImageIO.write(image, "png", output.resolve(name + "-" + size + ".png").toFile());
    }

    private void home() throws IOException {
        ui.confirmCode(ui.firstStartUpToCode("usuaria", "frase de prueba uno"));
        ui.click("Usar esta carpeta");
        ui.fillWithMadeUpData();
        ui.fillTheDay();
        ui.click("Pacientes");
        ui.click("Inicio");
        shot("05-inicio");
    }

    private void commonScreens() throws IOException {
        ui.confirmCode(ui.firstStartUpToCode("usuaria", "frase de prueba uno"));
        ui.click("Usar esta carpeta");
        ui.fillWithMadeUpData();
        ui.fillTheDay();
        ui.click("Pacientes");
        shot("06-pacientes");
        ui.click("Inicio");
        shot("05-inicio");
        ui.click("Agenda");
        ui.type(0, "Prueba");
        shot("09c-agenda-busqueda");
        ui.escape();
        ui.click("+ Agendar cita");
        ui.type(3, "Prueba");
        shot("11-agendar");
        ui.click("Cancelar");
        ui.click("Inicio");
        ui.leaveTheBackupLate("frase de prueba uno");
        ui.click("Pacientes");
        ui.click("Inicio");
        // The notice that the backup just failed, over that of a late one.
        ui.click("Entendido");
        shot("05b-inicio-respaldo-atrasado");
    }

    private void walk() throws IOException {
        shot("01-primer-arranque");
        ui.click("Restaurar un respaldo");
        shot("01b-restaurar");
        ui.click("Atrás");
        ui.click("Empezar desde cero");
        shot("02-datos-de-la-medica");
        ui.click("Atrás");
        String code = ui.firstStartUpToCode("usuaria", "frase de prueba uno");
        shot("03-codigo-de-recuperacion");
        ui.click("Ya lo anoté");
        shot("03b-confirmar-codigo");
        ui.click("Atrás");
        ui.confirmCode(code);
        shot("04-carpeta-de-respaldo");
        ui.click("Usar esta carpeta");
        ui.fillWithMadeUpData();
        long patient = ui.patientId("Ejemplo");
        long appointment = ui.appointmentId(4);

        ui.click("Inicio");
        shot("05-inicio");
        ui.click("Pacientes");
        shot("06-pacientes");
        ui.click("+ Nuevo paciente");
        shot("07-registrar-paciente");
        ui.click("Guardar paciente");
        shot("07b-faltan-datos");
        ui.run(() -> ui.shell.main().showRecord(patient));
        shot("08-resumen-del-paciente");
        long incomplete = ui.onWorkerCreateIncomplete("Paciente Incompleta", "555-000-0099");
        ui.run(() -> ui.shell.main().showRecord(incomplete));
        shot("08b-resumen-datos-incompletos");
        ui.click("Completar datos");
        shot("08c-completar-datos");
        ui.click("Agenda");
        shot("09-agenda-semana");
        ui.click("Día");
        shot("09b-agenda-dia");
        ui.click("Semana");
        ui.type(0, "Prueba");
        shot("09c-agenda-busqueda");
        ui.type(0, "");
        ui.run(() -> ui.shell.main().showDetail(appointment));
        shot("10-detalle-de-cita");
        ui.click("Cancelar cita");
        shot("10b-confirmar-cancelacion");
        ui.click("Volver");
        ui.click("Cerrar");
        ui.run(() -> ui.shell.main().showSchedule(ui.clock.instant()
                .atZone(ui.clock.getZone()).toLocalDateTime()));
        shot("11-agendar");
        ui.click("Cancelar");
        ui.clock.advance(Duration.ofMinutes(11));
        ui.run(() -> ui.shell.controller().tick());
        shot("12-bloqueo");
        for (int i = 0; i < 10 && !ui.text().contains("Demasiados intentos"); i++) {
            ui.type(0, "otra frase");
            ui.click("Desbloquear");
        }
        shot("12c-bloqueo-con-espera");
        ui.clock.advance(Duration.ofHours(1));
        ui.run(() -> ui.shell.controller().tick());
        ui.type(0, "frase de prueba uno");
        ui.click("Desbloquear");
        // A backup folder that stopped being one, to show the warning on closing.
        Path folder = ui.folders.suggestedBackupFolder().orElseThrow();
        delete(folder);
        Files.writeString(folder, "not a folder");
        ui.click("Cerrar sesión");
        shot("12b-cierre-con-problema");
        ui.click("Cerrar de todos modos");
        shot("13-inicio-de-sesion");
        ui.click("¿Olvidó su contraseña?");
        shot("14-recuperar-acceso");
        ui.click("Atrás");
        ui.failUntilAskedToWait();
        shot("15-espera-por-intentos");
    }

    private static void delete(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        }
    }
}
