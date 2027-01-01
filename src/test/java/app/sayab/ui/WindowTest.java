package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import app.sayab.AppLog;
import app.sayab.TestData;
import app.sayab.ThreadGuard;
import app.sayab.ui.SessionController.State;
import app.sayab.ui.common.WindowFit;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javafx.scene.input.KeyCode;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P6-05, P6-07 and P6-14 on the real window, without a screen. */
class WindowTest {

    private static final String PASSWORD = "frase de prueba uno";

    @TempDir
    Path temporary;

    private UiDriver ui;
    private Handler file;
    private final List<String> logged = new ArrayList<>();
    private final Handler memory = new Handler() {
        @Override
        public void publish(LogRecord record) {
            logged.add(record.getLevel() + " " + record.getMessage() + " "
                    + record.getThrown());
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @BeforeEach
    void open() throws IOException {
        assumeTrue(UiDriver.startToolkit(), "JavaFX did not start");
        ui = new UiDriver(temporary, 1280, 672);
        file = AppLog.install(ui.folders.logs());
        Logger.getLogger("").addHandler(memory);
    }

    @AfterEach
    void close() {
        if (ui != null) {
            Logger.getLogger("").removeHandler(memory);
            ui.close();
            AppLog.uninstall(file);
            ThreadGuard.allowAll();
        }
    }

    private void install() {
        ui.confirmCode(ui.firstStartUpToCode("usuaria", PASSWORD));
        ui.click("Usar esta carpeta");
        assertEquals(State.OPEN, ui.state());
    }

    @Test
    void p605TheLockedWindowHoldsOnlyTheLockScreenAndKeepsWhatWasTyped() {
        install();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.type(0, "Nombre A Medias");
        assertTrue(ui.text().contains("Nombre A Medias"));

        ui.clock.advance(Duration.ofMinutes(11));
        ui.run(() -> ui.shell.controller().tick());

        assertEquals(State.LOCKED, ui.state());
        String locked = ui.text();
        assertTrue(locked.contains("Sayab está bloqueado"));
        assertFalse(locked.contains("Nombre A Medias"));
        assertFalse(locked.contains("Pacientes"));

        ui.type(0, PASSWORD);
        ui.click("Desbloquear");
        assertEquals(State.OPEN, ui.state());
        assertTrue(ui.text().contains("Nombre A Medias"));
    }

    @Test
    void p610AClickOnAnEmptyTimeSchedulesAndOnAnAppointmentOpensIt() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");

        // Monday, the first column, 347 minutes below 7:00: 12:47, rounded down to 12:40.
        ui.clickOn("rejilla", 0, 56 + 20, 347 * 1.2);
        String dialog = ui.text();
        assertTrue(dialog.contains("Agendar cita"));
        assertTrue(dialog.contains("12:40"), dialog);
        ui.click("Cancelar");

        ui.clickOn("cita", 0, 5, 5);
        assertTrue(ui.text().contains("Ejemplo Prueba, Paciente\nTeléfono"));
        assertFalse(ui.draggable("cita"));
        assertFalse(ui.draggable("rejilla"));
    }

    // The date is typed and the button fired with the focus still in the field.
    @Test
    void p6b08ADateTypedInItsBoxIsTakenWhenSaving() {
        install();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.type(0, "Paciente");
        ui.type(1, "555-000-0007");
        ui.type(2, "Escrita");
        ui.type(4, "5/3/1980");
        ui.click("Guardar paciente");

        assertTrue(ui.text().contains("Complete los datos marcados en rojo."), ui.text());
        assertTrue(ui.text().contains("05/03/1980"), ui.text());
    }

    @Test
    void p6b08WhileAskedToWaitOnlyTheWaitIsSaidAndEnteringIsOff() {
        install();
        ui.click("Cerrar sesión");
        ui.failUntilAskedToWait();

        String text = ui.text();
        assertTrue(text.contains("Demasiados intentos"), text);
        assertFalse(text.contains("incorrect"), text);
        assertTrue(ui.disabled("Entrar"));

        ui.clock.advance(Duration.ofHours(1));
        ui.run(() -> { });
        ui.click("¿Olvidó su contraseña?");
        ui.click("Atrás");
    }

    @Test
    void theLoginCardSaysWhichVersionIsInstalled() {
        install();
        String before = System.getProperty("jpackage.app-version");
        try {
            System.clearProperty("jpackage.app-version");
            ui.click("Cerrar sesión");
            assertTrue(ui.text().contains("Versión desarrollo"), ui.text());
            System.setProperty("jpackage.app-version", "0.6.41");
            ui.click("¿Olvidó su contraseña?");
            ui.click("Atrás");
            assertTrue(ui.text().contains("Versión 0.6.41"), ui.text());
        } finally {
            if (before == null) {
                System.clearProperty("jpackage.app-version");
            } else {
                System.setProperty("jpackage.app-version", before);
            }
        }
    }

    @Test
    void p6b07EscAndAClickOutsideCloseNoticesButNotConfirmations() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");

        ui.clickOn("cita", 0, 5, 5);
        assertEquals(1, ui.count("tarjeta"));
        ui.escape();
        assertEquals(0, ui.count("tarjeta"));
        ui.clickOn("cita", 0, 5, 5);
        ui.clickOutside();
        assertEquals(0, ui.count("tarjeta"));

        long patient = ui.patientId("Ejemplo");
        ui.run(() -> ui.shell.main().showRecord(patient));
        ui.click("Archivar");
        ui.escape();
        ui.clickOutside();
        assertTrue(ui.text().contains("Archivar paciente"));
        ui.click("Volver");
        assertFalse(ui.text().contains("Archivar paciente"));
    }

    @Test
    void p6b07AFormWithSomethingTypedAsksBeforeClosing() {
        install();
        ui.click("Agenda");
        ui.click("+ Agendar cita");
        ui.escape();
        assertFalse(ui.text().contains("Agendar cita\nFecha"));
        assertEquals(0, ui.count("tarjeta"));

        ui.click("+ Agendar cita");
        ui.choose("Paciente nuevo");
        ui.run(() -> { });
        ui.type(3, "Nombre A Medias");
        ui.escape();
        assertTrue(ui.text().contains("¿Descartar los cambios?"), ui.text());
        ui.escape();
        assertTrue(ui.text().contains("¿Descartar los cambios?"));
        ui.click("Volver");
        assertTrue(ui.text().contains("Nombre A Medias"));
        ui.clickOutside();
        ui.click("Descartar");
        assertEquals(0, ui.count("tarjeta"));
    }

    @Test
    void p6b05TheLinkOfARowSchedulesForThatPatient() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Pacientes");
        ui.click("+ Agendar cita");

        String text = ui.text();
        assertTrue(text.contains("Elegido: "), text);
        ui.escape();
        assertEquals(0, ui.count("tarjeta"));
    }

    // No text falls back to a font of the system, and what is bold is drawn so.
    @Test
    void p6b01TheScreensUseTheFontsOfTheDesign() {
        install();
        ui.fillWithMadeUpData();
        for (String page : new String[] {"Inicio", "Pacientes", "Agenda"}) {
            ui.click(page);
            var fonts = ui.fonts();
            assertTrue(fonts.values().stream()
                    .allMatch(font -> font.startsWith("Baloo 2") || font.startsWith("Nunito")),
                    fonts.toString());
            assertEquals("Nunito ExtraBold", fonts.get("Sayab"));
            assertEquals("Nunito Bold", fonts.get(TestData.DOCTOR_NAME), fonts.toString());
            assertEquals("Baloo 2 Bold", fonts.get("Cerrar sesión"), fonts.toString());
        }
    }

    @Test
    void titlesAreSmoothedInGrayAndTheRestForAnLcdScreen() {
        assertEquals(List.of(), ui.wronglySmoothed(), "primer arranque");
        install();
        ui.fillWithMadeUpData();
        for (String page : new String[] {"Inicio", "Pacientes", "Agenda"}) {
            ui.click(page);
            assertEquals(List.of(), ui.wronglySmoothed(), page);
            assertTrue(ui.inGray().containsAll(List.of("Sayab", page)), page + ui.inGray());
        }
        ui.click("+ Agendar cita");
        assertEquals(List.of(), ui.wronglySmoothed(), "Agendar cita");
        ui.escape();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.type(0, "Paciente");
        assertEquals(List.of(), ui.wronglySmoothed(), "alta");
    }

    // Clicks, searches and window heights; every single layout pass is looked at.
    @Test
    void theSideMenuStaysWhereItIsWhateverIsClickedOrSearched() {
        int run = 0;
        for (int height : new int[] {832, 672, 640}) {
            ui.close();
            ui = new UiDriver(temporary.resolve("height" + run++), 1280, height);
            install();
            ui.fillWithMadeUpData();
            var expected = ui.menuPositions(null, 1).getFirst();
            var always = java.util.Collections.nCopies(5, expected);
            for (String page : new String[] {"Agenda", "Agenda", "Inicio", "Pacientes"}) {
                assertEquals(always, ui.menuPositions(page, 5), height + " " + page);
            }
            ui.click("Agenda");
            ui.type(0, "Prueba");
            assertEquals(always, ui.menuPositions(null, 5), height + " búsqueda");
            assertEquals(always, ui.menuPositions("Día", 5), height + " día");
            assertEquals(1, ui.menuEntryShapes().size(), ui.menuEntryShapes().toString());
        }
    }

    // The client areas of a maximized window at 100 % and 150 %, and the two window sizes; the
    // prototype band takes height too.
    @Test
    void homeNeedsNoScrollBarWithTwelveAppointments() {
        int run = 0;
        for (int[] size : new int[][] {{1366, 768}, {1366, 689}, {1280, 720}, {1280, 641}}) {
            String where = size[0] + "x" + size[1];
            ui.close();
            ui = new UiDriver(temporary.resolve("home" + run++),
                    WindowFit.of(0, 0, size[0], size[1]), true);
            install();
            ui.fillWithMadeUpData();
            ui.fillTheDay();
            ui.click("Pacientes");
            ui.click("Inicio");
            assertTrue(ui.text().contains("Citas de hoy\n11\n"), where + ui.text());
            assertEquals(Set.of(13.0, 15.0, 22.0), ui.cardFontSizes(), where);
            assertTrue(ui.overflow() <= 0, where + " overflows by " + ui.overflow());
            assertEquals(List.of(), ui.cut(), where);
            var today = ui.tables().get(0);
            var recent = ui.tables().get(1);
            // The day scrolls on its own; the five latest patients are all in sight.
            assertEquals(12, today.rows(), where);
            assertTrue(today.scrolls(), where + today);
            assertEquals(5, recent.rows(), where);
            assertFalse(recent.scrolls(), where + recent);
        }
    }

    @Test
    void homeNeedsNoScrollBarWithTheLateBackupNotice() {
        int run = 0;
        for (int[] size : new int[][] {{1366, 689}, {1280, 641}}) {
            String where = size[0] + "x" + size[1];
            ui.close();
            ui = new UiDriver(temporary.resolve("aviso" + run++),
                    WindowFit.of(0, 0, size[0], size[1]), true);
            install();
            ui.fillWithMadeUpData();
            ui.leaveTheBackupLate(PASSWORD);
            ui.click("Pacientes");
            ui.click("Inicio");
            // The application also says that the backup just failed; that one is closed first.
            ui.click("Entendido");
            assertTrue(ui.text().contains("Lleva más de 3 días"), where + ui.text());
            assertTrue(ui.overflow() <= 0, where + " overflows by " + ui.overflow());
            assertEquals(List.of(), ui.cut(), where);
            var today = ui.tables().get(0);
            assertEquals(12, today.rows(), where);
            assertTrue(today.scrolls(), where + today);
            // The header and two rows at least.
            assertTrue(today.height() >= 38 + 2 * 40, where + today);
            assertEquals(5, ui.tables().get(1).rows(), where);
            assertFalse(ui.tables().get(1).scrolls(), where);
        }
    }

    // 1920x1009 is the client area of a maximized window on 1920x1080 at 100 %.
    @Test
    void theFourCardsShareTheHeightOfTheDay() {
        int run = 0;
        for (int[] size : new int[][] {{1920, 1009}, {1280, 832}, {1366, 689}, {1280, 641}}) {
            String where = size[0] + "x" + size[1];
            ui.close();
            ui = new UiDriver(temporary.resolve("tarjetas" + run++),
                    UiDriver.window(size[0], size[1]), true);
            install();
            ui.fillWithMadeUpData();
            ui.fillTheDay();
            ui.click("Pacientes");
            ui.click("Inicio");
            assertEquals(size[0], ui.shell.scene().getWidth(), where);
            assertEquals(size[1], ui.shell.scene().getHeight(), where);
            var cards = ui.allBoundsOf("indicadora");
            var day = ui.allBoundsOf("table-view").get(0);
            assertEquals(4, cards.size(), where);
            for (var card : cards) {
                assertEquals(cards.get(0).getHeight(), card.getHeight(), 1, where + cards);
                assertTrue(card.getHeight() <= 162, where + cards);
            }
            // No hole under them: they end where the table of the day does.
            assertEquals(day.getMaxY(), cards.get(3).getMaxY(), 8, where + cards + day);
            assertTrue(ui.overflow() <= 0, where + " overflows by " + ui.overflow());
        }
    }

    @Test
    void aLongNameInTheNextAppointmentDoesNotMakeHomeTaller() {
        ui.close();
        ui = new UiDriver(temporary.resolve("largo"), WindowFit.of(0, 0, 1280, 641), true);
        install();
        ui.fillWithMadeUpData("Nombre Ficticio Larguísimo");
        ui.click("Pacientes");
        ui.click("Inicio");
        assertTrue(ui.text().contains("10:00\ncon Nombre Ficticio"), ui.text());
        assertTrue(ui.overflow() <= 0, "overflows by " + ui.overflow());
    }

    @Test
    void aTakenTimeSaysWithWhomAndKeepsTheNameOutOfTheLog() throws IOException {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        // Today at 10:00 there is one already.
        ui.run(() -> ui.shell.main().showSchedule(TestData.TODAY.atTime(10, 10)));
        ui.choose("Paciente nuevo");
        ui.type(3, "Nombre Nuevo");
        ui.type(4, "555-000-0042");
        ui.click("Agendar");

        assertTrue(ui.text().contains("Ese horario se cruza con la cita de Simulada Prueba,"
                + " Paciente (10:00 a "), ui.text());
        assertTrue(ui.text().contains("). Elija otra hora."), ui.text());
        String written = String.join("\n", logged);
        assertTrue(written.contains("INFO Operation refused"), written);
        assertFalse(written.contains("SEVERE"), written);
        for (String secret : new String[] {"Simulada", "Nombre Nuevo", "555-000", "se cruza"}) {
            assertFalse(written.contains(secret), secret);
        }
    }

    @Test
    void aTimeIsTypedMovedWithTheArrowsAndNormalisedOnLeaving() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        ui.click("+ Agendar cita");

        ui.typeTime("930");
        assertEquals("9:30", ui.timeShown());
        ui.leaveTheTimeField();
        assertEquals("09:30", ui.timeShown());
        ui.pressOnTime(KeyCode.UP);
        assertEquals("09:40", ui.timeShown());
        ui.pressOnTime(KeyCode.DOWN);
        ui.pressOnTime(KeyCode.DOWN);
        assertEquals("09:20", ui.timeShown());

        ui.typeTime("2500");
        ui.leaveTheTimeField();
        assertEquals("25:00", ui.timeShown());
        assertTrue(ui.text().contains("La hora va de 00:00 a 23:59."), ui.text());
        assertEquals(1, ui.count("hora-mal"));
        ui.typeTime("9");
        assertFalse(ui.text().contains("La hora va de"), ui.text());
        assertEquals(0, ui.count("hora-mal"));
    }

    // With the focus still on it, as when Enter saves.
    @Test
    void theTimeBeingTypedCountsWhenSaving() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        ui.run(() -> ui.shell.main().showSchedule(TestData.TODAY.plusDays(3).atTime(9, 0)));
        ui.choose("Paciente nuevo");
        ui.type(3, "Nombre Nuevo");
        ui.type(4, "555-000-0042");

        ui.typeTime("2460");
        ui.click("Agendar");
        assertTrue(ui.text().contains("La hora va de 00:00 a 23:59."), ui.text());
        assertFalse(ui.text().contains("Falta"), ui.text());

        ui.typeTime("1815");
        ui.click("Agendar");
        assertTrue(ui.onWorker(() -> ui.contextForTests().clinic().appointments()
                .conflictAt(TestData.TODAY.plusDays(3).atTime(18, 15)).isPresent()));
    }

    @Test
    void movingAnAppointmentOntoAnotherSaysWithWhom() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        long appointment = ui.appointmentId(4);
        ui.run(() -> ui.shell.main().showDetail(appointment));
        // The appointment of 12:30 moved to the time of that of 10:00.
        ui.time(LocalTime.of(10, 0));
        ui.click("Reprogramar");

        assertTrue(ui.text().contains("se cruza con la cita de Simulada Prueba, Paciente"),
                ui.text());
    }

    @Test
    void aWrongPasswordIsNotAFailureOfTheApplication() {
        install();
        ui.click("Cerrar sesión");
        logged.clear();
        ui.type(0, "usuaria");
        ui.type(1, "contraseña equivocada");
        ui.click("Entrar");

        assertTrue(logged.stream().noneMatch(line -> line.startsWith("SEVERE")),
                logged.toString());
    }

    @Test
    void theSearchOfTheAgendaFloatsOverTheGridAndClosesWithEscOrAClickOutside() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        var grid = ui.boundsOf("rejilla-marco");
        ui.type(0, "Prueba");

        assertEquals(1, ui.count("resultados"));
        assertEquals(grid, ui.boundsOf("rejilla-marco"));
        assertTrue(ui.boundsOf("resultados").getMaxY() > grid.getMinY());
        ui.escape();
        assertEquals(0, ui.count("resultados"));
        ui.press("text-field");
        assertEquals(1, ui.count("resultados"));
        ui.press("renglon");
        assertEquals(1, ui.count("resultados"));
        ui.press("rejilla");
        assertEquals(0, ui.count("resultados"));
        // The click that closed it does not schedule.
        ui.clickOn("rejilla", 0, 76, 600);
        assertEquals(0, ui.count("tarjeta"));
    }

    @Test
    void theStateOfARowSitsOnTheLineOfTheOthers() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Inicio");

        for (List<Double> row : ui.rowBaselines()) {
            for (double baseline : row) {
                assertEquals(row.getFirst(), baseline, 0.5, row.toString());
            }
        }
    }

    @Test
    void theArrowsCanBeHitAndArchivedPatientsHaveNoActionColumn() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        assertTrue(ui.arrowSides().size() >= 4);
        assertTrue(ui.arrowSides().stream().allMatch(side -> side >= 32),
                ui.arrowSides().toString());
        ui.click("Pacientes");
        assertEquals(2, ui.arrowSides().size());
        assertTrue(ui.arrowSides().stream().allMatch(side -> side >= 32),
                ui.arrowSides().toString());

        assertTrue(ui.columns().contains("Acción"));
        ui.select(1);
        assertFalse(ui.columns().contains("Acción"));
        ui.select(0);
        assertTrue(ui.columns().contains("Acción"));
    }

    @Test
    void anUnknownSexIsADashAndANewPatientOfTheAgendaHasNoMarks() {
        install();
        ui.onWorkerCreateIncomplete("Paciente Incompleta", "555-000-0099");
        ui.click("Pacientes");
        ui.click("Inicio");
        assertTrue(ui.text().contains("555-000-0099\n—\n—\n"), ui.text());
        ui.click("+ Agendar cita");
        ui.choose("Paciente nuevo");
        assertFalse(ui.text().contains("(obligatorio)"));
    }

    @Test
    void p6b01TheTextOfControlsIsCentredAndRowsKeepTheirHeight() {
        install();
        ui.fillWithMadeUpData();
        for (String page : new String[] {"Inicio", "Pacientes", "Agenda"}) {
            ui.click(page);
            assertEquals(List.of(), ui.unbalanced(), page);
            if (!page.equals("Agenda")) {
                assertEquals(Set.of(40.0), ui.rowHeights(), page);
            }
        }
        ui.click("+ Agendar cita");
        assertEquals(List.of(), ui.unbalanced(), "Agendar cita");
    }

    @Test
    void p6bTheAgendaOpensWithAMarginOverItsFirstAppointmentAndCutsNone() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        for (String view : new String[] {"Semana", "Día"}) {
            ui.click(view);
            List<double[]> blocks = ui.blocksBelowTheTop();
            // The first of the week, and of Wednesday, is at 8:00; now is 9:00.
            assertEquals(20, blocks.stream().mapToDouble(b -> b[0]).filter(y -> y >= 0).min()
                    .orElseThrow(), 1, view);
            assertTrue(blocks.stream().noneMatch(b -> b[0] < -0.5 && b[0] + b[1] > 0.5), view);
        }
    }

    @Test
    void p6bACancelledStripSaysNothingUntilHovered() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");

        List<String> strip = List.of("Cancelada: 10:00, Demostración Prueba, Paciente");
        assertTrue(ui.blocks().contains(strip), ui.blocks().toString());
        ui.click("Día");
        assertTrue(ui.blocks().contains(strip), ui.blocks().toString());
    }

    @Test
    void p6bTheLockScreenCountsTheWaitDownWithItsButtonOff() {
        install();
        ui.clock.advance(Duration.ofMinutes(11));
        ui.run(() -> ui.shell.controller().tick());
        for (int i = 0; i < 10 && !ui.text().contains("Demasiados intentos"); i++) {
            ui.type(0, "contraseña equivocada");
            ui.click("Desbloquear");
        }
        assertTrue(ui.disabled("Desbloquear"));
        String first = ui.text();

        ui.clock.advance(Duration.ofSeconds(1));
        ui.run(() -> ui.shell.controller().tick());
        assertNotEquals(first, ui.text());
        ui.clock.advance(Duration.ofHours(1));
        ui.run(() -> ui.shell.controller().tick());
        assertFalse(ui.text().contains("Demasiados intentos"), ui.text());
        assertFalse(ui.disabled("Desbloquear"));
        ui.type(0, PASSWORD);
        ui.click("Desbloquear");
        assertEquals(State.OPEN, ui.state());
    }

    @Test
    void p6bNothingIsCutInTheSmallWindows() throws IOException {
        int run = 0;
        for (int[] size : new int[][] {{1280, 672}, {1200, 640}}) {
            ui.close();
            ui = new UiDriver(temporary.resolve("window" + run++), size[0], size[1]);
            install();
            ui.fillWithMadeUpData();
            String at = size[0] + " ";
            for (String page : new String[] {"Inicio", "Pacientes", "Agenda"}) {
                ui.click(page);
                assertEquals(List.of(), ui.cut(), at + page);
            }
            ui.clickOn("cita", 0, 5, 5);
            assertEquals(List.of(), ui.cut(), at + "detalle");
            ui.escape();
            ui.click("+ Agendar cita");
            assertEquals(List.of(), ui.cut(), at + "agendar");
            ui.escape();
            ui.click("Pacientes");
            ui.click("+ Nuevo paciente");
            ui.click("Guardar paciente");
            assertEquals(List.of(), ui.cut(), at + "alta");
            long patient = ui.patientId("Ejemplo");
            ui.run(() -> ui.shell.main().showRecord(patient));
            assertEquals(List.of(), ui.cut(), at + "ficha");
        }
    }

    @Test
    void p6bAWeekBlockHasTheTimeAboveTheNameAndADayBlockOneLine() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");

        String name = "Ejemplo Prueba, Paciente";
        assertTrue(ui.blocks().contains(List.of("09:00", name, name)), ui.blocks().toString());

        ui.click("Día");
        String today = "Muestra Prueba, Paciente";
        assertTrue(ui.blocks().contains(List.of("08:00 " + today, today)),
                ui.blocks().toString());
    }

    @Test
    void p6b06ChoosingWhatWasSearchedMarksItInTheGrid() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        assertEquals(0, ui.count("cita-resaltada"));

        ui.type(0, "Borrador");
        String found = ui.text().lines()
                .filter(line -> line.startsWith("Borrador Prueba, Paciente, "))
                .findFirst()
                .orElseThrow(() -> new AssertionError(ui.text()));
        ui.click(found);
        assertEquals(1, ui.count("cita-resaltada"));
    }

    @Test
    void p6b06TodayAndTheTimeAreMarkedOnlyInTheCurrentWeek() {
        install();
        ui.click("Agenda");
        assertEquals(1, ui.count("columna-hoy"));
        assertEquals(1, ui.count("linea-ahora"));
        ui.click("▸");
        assertEquals(0, ui.count("columna-hoy"));
        assertEquals(0, ui.count("linea-ahora"));
    }

    @Test
    void p613ASmallScreenIsWarnedAboutAndAPrototypeSaysSo() {
        assertFalse(ui.text().contains("Prototipo"));
        ui.close();
        ui = new UiDriver(temporary.resolve("otra"), WindowFit.of(0, 0, 1180, 620), true);

        String text = ui.text();
        assertTrue(text.contains("Pantalla pequeña"));
        assertTrue(text.contains("Prototipo: no capture pacientes reales"));
        ui.click("Entendido");
        assertFalse(ui.text().contains("Pantalla pequeña"));
    }

    @Test
    void p607AndP614EveryScreenWithoutDiskOnItsThreadOrDataInTheLogs() throws IOException {
        String code = ui.firstStartUpToCode("usuaria", PASSWORD);
        ui.confirmCode(code);
        ui.click("Usar esta carpeta");
        ui.fillWithMadeUpData();
        long patient = ui.patientId("Ejemplo");
        long appointment = ui.appointmentId(4);

        ui.click("Inicio");
        assertTrue(ui.text().contains("Citas de hoy"));
        ui.click("Pacientes");
        assertTrue(ui.text().contains("Ejemplo Prueba, Paciente"));
        ui.click("+ Nuevo paciente");
        ui.click("Guardar paciente");
        ui.click("Cancelar");
        ui.run(() -> ui.shell.main().showRecord(patient));
        assertTrue(ui.text().contains("Calle Ficticia 1"));
        ui.click("Archivar");
        ui.click("Volver");
        ui.click("Agenda");
        assertTrue(ui.text().contains("Ejemplo"));
        ui.run(() -> ui.shell.main().showSchedule(ui.clock.instant()
                .atZone(ui.clock.getZone()).toLocalDateTime()));
        ui.click("Agendar");
        ui.click("Cancelar");
        ui.run(() -> ui.shell.main().showDetail(appointment));
        ui.click("No se presentó");
        ui.click("Volver");
        // Rescheduling closes the dialog.
        ui.click("Reprogramar");
        ui.run(() -> ui.shell.main().showDetail(appointment));
        ui.click("Cerrar");

        // A failure on the way out, with the data on screen.
        Path folder = ui.folders.suggestedBackupFolder().orElseThrow();
        try (Stream<Path> backups = Files.list(folder)) {
            for (Path backup : backups.toList()) {
                Files.delete(backup);
            }
        }
        Files.delete(folder);
        Files.writeString(folder, "not a folder");
        ui.click("Cerrar sesión");
        assertEquals(State.CLOSING, ui.state());
        String warning = ui.text();
        ui.click("Cerrar de todos modos");
        assertEquals(State.LOGIN, ui.state());
        ui.type(0, "usuaria");
        ui.type(1, "contraseña equivocada");
        ui.click("Entrar");
        String error = ui.text();

        assertEquals(List.of(), ui.uncaught);
        StringBuilder written = new StringBuilder(String.join("\n", logged));
        try (Stream<Path> logs = Files.list(ui.folders.logs())) {
            // Not the .lck of the open handler: it holds nothing and Windows does not let it be read.
            for (Path log : logs.filter(path -> !path.toString().endsWith(".lck")).toList()) {
                written.append(new String(Files.readAllBytes(log), StandardCharsets.UTF_8));
            }
        }
        for (String secret : new String[] {PASSWORD, code, "contraseña equivocada",
            "Ejemplo", "Ficticia", "555-000"}) {
            assertFalse(written.toString().contains(secret), secret);
        }
        for (String message : new String[] {warning, error}) {
            assertFalse(message.contains("Exception"));
            assertFalse(message.contains(PASSWORD));
            assertFalse(message.contains("Ejemplo"));
        }
        assertFalse(written.toString().contains("Disk access on the interface thread"));
    }
}
