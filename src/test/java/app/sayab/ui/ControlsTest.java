package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import app.sayab.clinic.Patients;
import app.sayab.ui.common.Widgets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.property.SimpleObjectProperty;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableRow;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Lists, dates, focus, selection and the rest of what the interface review asked for. */
class ControlsTest {

    private static final String PASSWORD = "frase de prueba uno";

    @TempDir
    Path temporary;

    private UiDriver ui;

    @BeforeEach
    void open() {
        assumeTrue(UiDriver.startToolkit(), "No screen to start JavaFX on");
        ui = new UiDriver(temporary, 1280, 832);
    }

    @AfterEach
    void close() {
        if (ui != null) {
            ui.close();
        }
    }

    private String install() {
        String code = ui.firstStartUpToCode("usuaria", PASSWORD);
        ui.confirmCode(code);
        ui.click("Usar esta carpeta");
        return code;
    }

    @Test
    void aListOpensWithDownOrSpaceWithoutChangingAndEnterChooses() {
        install();
        ui.click("Pacientes");
        ComboBox<?> filter = ui.first(ComboBox.class, box -> true);
        ui.focus(filter);
        Object before = filter.getValue();
        for (KeyCode[] opening : new KeyCode[][] {{KeyCode.DOWN}, {KeyCode.SPACE},
            {KeyCode.ALT, KeyCode.DOWN}, {KeyCode.F4}}) {
            ui.keys(opening);
            assertTrue(filter.isShowing(), List.of(opening).toString());
            assertEquals(before, filter.getValue(), List.of(opening).toString());
            ui.keys(KeyCode.ESCAPE);
            assertFalse(filter.isShowing(), List.of(opening).toString());
        }

        ui.keys(KeyCode.DOWN);
        ui.keys(KeyCode.DOWN);
        ui.keys(KeyCode.ENTER);
        assertFalse(filter.isShowing());
        assertEquals(Patients.Filter.ARCHIVED, filter.getValue());
    }

    @Test
    void escClosesOnlyTheListOrTheCalendarOfADialog() {
        install();
        ui.click("Agenda");
        var chosen = new SimpleObjectProperty<String>();
        ui.run(() -> {
            var overlay = ui.shell.main().overlay();
            overlay.show(400, overlay::close,
                    Widgets.choice(List.of("uno", "dos"), chosen, text -> text));
        });
        ComboBox<?> list = ui.first(ComboBox.class, box -> true);
        ui.focus(list);
        ui.keys(KeyCode.SPACE);
        assertTrue(list.isShowing());
        ui.keys(KeyCode.ESCAPE);
        assertFalse(list.isShowing());
        assertTrue(ui.shell.main().overlay().node().isVisible(), "the dialog stays");
        ui.keys(KeyCode.ESCAPE);
        assertFalse(ui.shell.main().overlay().node().isVisible());

        ui.click("+ Agendar cita");
        DatePicker calendar = ui.first(DatePicker.class, picker -> true);
        ui.focus(calendar.getEditor());
        ui.keys(KeyCode.F4);
        assertTrue(calendar.isShowing());
        ui.keys(KeyCode.ESCAPE);
        assertFalse(calendar.isShowing());
        assertTrue(ui.text().contains("Agendar cita\n"), ui.text());
    }

    @Test
    void theSexIsChosenWithOneButtonOfItsOwn() {
        install();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.type(0, "Paciente");
        ui.type(1, "555-000-0007");
        ui.type(2, "Nuevo");
        ui.type(4, "01012000");
        ui.choose("Femenino");
        // The blood type is still a list.
        ui.select(0);
        ui.click("Guardar paciente");
        assertEquals(Patients.Sex.F, ui.onWorker(() -> ui.contextForTests().clinic().patients()
                .search("Nuevo", Patients.Filter.ACTIVE, 0, 1).patients().getFirst().data()
                .sex()));
    }

    @Test
    void aDateGetsItsBarsAndIsWrittenInFullOnLeaving() {
        install();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        DatePicker birth = ui.first(DatePicker.class, picker -> true);
        TextField editor = birth.getEditor();
        String[][] cases = {
            {"01012027", "01/01/2027", "01/01/2027"},
            {"1/1/27", "1/1/27", "01/01/1927"},
            {"010126", "01/01/26", "01/01/2026"},
            // What is no date stays as typed, to be set right.
            {"31022000", "31/02/2000", "31/02/2000"}};
        for (String[] one : cases) {
            ui.focus(editor);
            ui.run(() -> {
                editor.selectAll();
                for (char key : one[0].toCharArray()) {
                    editor.replaceSelection(String.valueOf(key));
                }
            });
            assertEquals(one[1], editor.getText(), one[0]);
            ui.focus(ui.first(TextField.class, field -> field != editor));
            assertEquals(one[2], editor.getText(), one[0]);
        }
    }

    @Test
    void anEmptyDateIsMissingAndOnlyATypedOneIsWrong() {
        install();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.click("Guardar paciente");
        assertFalse(ui.text().contains("dd/mm/aaaa.\n"), ui.text());
        ui.type(4, "31/02");
        ui.click("Guardar paciente");
        assertTrue(ui.text().contains("Escriba una fecha como dd/mm/aaaa."), ui.text());
    }

    @Test
    void aDateThatDoesNotExistIsSaidOnceUnderItsField() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Pacientes");
        ui.click("+ Nuevo paciente");
        ui.type(0, "Paciente");
        ui.type(1, "555-000-0007");
        ui.type(2, "Nuevo");
        ui.choose("Femenino");
        ui.select(0);
        ui.type(4, "31/02/2027");
        ui.click("Guardar paciente");
        assertOnceAndNothingElse("Esa fecha no existe.");
        ui.click("Cancelar");
        ui.click("Descartar");

        ui.click("Agenda");
        ui.click("+ Agendar cita");
        ui.choose("Paciente nuevo");
        ui.type(3, "Nombre Nuevo");
        ui.type(4, "555-000-0042");
        ui.type(1, "31/02/2027");
        ui.click("Agendar");
        assertOnceAndNothingElse("Esa fecha no existe.");
        ui.escape();
        ui.click("Descartar");

        long appointment = ui.appointmentId(4);
        ui.run(() -> ui.shell.main().showDetail(appointment));
        DatePicker day = ui.first(DatePicker.class, picker -> true);
        ui.run(() -> day.getEditor().setText("31/02/2027"));
        ui.click("Reprogramar");
        assertOnceAndNothingElse("Esa fecha no existe.");
    }

    private void assertOnceAndNothingElse(String message) {
        List<String> errors = UiDriver.fx(() -> ui.shell.scene().getRoot().lookupAll(".error")
                .stream().filter(Label.class::isInstance).map(Label.class::cast)
                .filter(label -> inSight(label) && !label.getText().isEmpty())
                .map(Label::getText).toList());
        assertEquals(List.of(message), errors);
    }

    private static boolean inSight(Node node) {
        for (Node one = node; one != null; one = one.getParent()) {
            if (!one.isVisible()) {
                return false;
            }
        }
        return true;
    }

    @Test
    void theFootOfTheAppointmentFormDoesNotRepeatWhatTheFieldsSay() {
        install();
        ui.click("Agenda");
        ui.click("+ Agendar cita");
        ui.click("Agendar");
        assertTrue(ui.text().contains("Elija un paciente de la lista."), ui.text());
        assertFalse(ui.text().contains("Falta:"), ui.text());
    }

    @Test
    void theListOfTheAppointmentFormSaysWhatToTypeBeforeASearch() {
        install();
        ui.click("Agenda");
        ui.click("+ Agendar cita");
        String hint = "Escriba el nombre o el teléfono del paciente.";
        assertTrue(ui.text().contains(hint), ui.text());
        ui.type(3, "Nadie");
        assertFalse(ui.text().contains(hint), ui.text());
        assertTrue(ui.text().contains("Ningún paciente coincide con la búsqueda. Elija"
                + " «Paciente nuevo» para registrarlo."), ui.text());
        ui.type(3, "");
        assertTrue(ui.text().contains(hint), ui.text());
    }

    private void archive(long id) {
        ui.onWorker(() -> {
            ui.contextForTests().clinic().patients().archive(id, false);
            return null;
        });
    }

    private void searchInANewAppointment(String text) {
        ui.click("Agenda");
        ui.click("+ Agendar cita");
        ui.type(3, text);
    }

    @Test
    void aSearchThatMatchesOneArchivedPatientNamesThem() {
        install();
        List<Long> ids = patientsToSearch(2);
        archive(ids.getFirst());
        searchInANewAppointment("Buscada 01");
        assertTrue(ui.text().contains("Buscada 01 está archivado. Desarchívelo en Pacientes"
                + " para agendarle una cita."), ui.text());
        assertFalse(ui.text().contains("Paciente nuevo» para registrarlo"), ui.text());
        // With an active one that matches, nothing is said of the archived.
        ui.type(3, "Buscada");
        assertFalse(ui.text().contains("archivado"), ui.text());
    }

    @Test
    void aSearchThatMatchesSeveralArchivedPatientsSaysSo() {
        install();
        patientsToSearch(2).forEach(this::archive);
        searchInANewAppointment("Buscada");
        assertTrue(ui.text().contains("Hay pacientes archivados con ese nombre. Desarchive el"
                + " que busca en Pacientes para agendarle una cita."), ui.text());
    }

    @Test
    void aSearchThatMatchesNobodyAtAllOffersANewPatient() {
        install();
        archive(patientsToSearch(1).getFirst());
        searchInANewAppointment("Nadie");
        assertTrue(ui.text().contains("Ningún paciente coincide con la búsqueda. Elija"
                + " «Paciente nuevo» para registrarlo."), ui.text());
        assertFalse(ui.text().contains("archivado"), ui.text());
    }

    @Test
    void theWantOfAPatientGoesAwayOnTypingOrChoosing() {
        install();
        patientsToSearch(2);
        String wanting = "Elija un paciente de la lista.";
        searchInANewAppointment("");
        ui.click("Agendar");
        assertTrue(ui.text().contains(wanting), ui.text());
        ui.type(3, "Busc");
        assertFalse(ui.text().contains(wanting), ui.text());

        ui.click("Agendar");
        assertTrue(ui.text().contains(wanting), ui.text());
        ListView<?> matches = ui.first(ListView.class, list -> true);
        ui.run(() -> matches.getSelectionModel().select(0));
        assertFalse(ui.text().contains(wanting), ui.text());
    }

    @Test
    void theRingGoesBackWithTheFocusOnlyIfAKeyClosedTheDialog() {
        install();
        ui.click("Agenda");
        Button opener = ui.first(Button.class, button -> "+ Agendar cita".equals(button.getText()));
        var ring = PseudoClass.getPseudoClass("foco-teclado");
        for (KeyCode key : new KeyCode[] {KeyCode.ESCAPE, KeyCode.SPACE, KeyCode.ENTER}) {
            ui.focus(opener);
            ui.click("+ Agendar cita");
            ui.focus(ui.first(Button.class, button -> "Cancelar".equals(button.getText())));
            ui.keys(key);
            assertEquals(opener, ui.focusOwner(), key.toString());
            assertTrue(opener.getPseudoClassStates().contains(ring), key.toString());
            // The frame itself: three fills, the first of the primary colour, 4 px outside.
            var fills = UiDriver.fx(() -> opener.getBackground().getFills());
            assertEquals(Color.web("#243B8F"), fills.getFirst().getFill());
            assertEquals(-4, fills.getFirst().getInsets().getTop());
        }

        // A click anywhere takes it away.
        press(ui.shell.scene().getRoot());
        assertFalse(opener.getPseudoClassStates().contains(ring));

        // Losing the focus too.
        ui.focus(opener);
        ui.click("+ Agendar cita");
        ui.keys(KeyCode.ESCAPE);
        assertTrue(opener.getPseudoClassStates().contains(ring));
        ui.focus(ui.first(Button.class, button -> "Día".equals(button.getText())));
        assertFalse(opener.getPseudoClassStates().contains(ring));

        // Closed with the mouse: the focus, without the ring.
        ui.focus(opener);
        ui.click("+ Agendar cita");
        press(ui.shell.main().overlay().node());
        ui.click("Cancelar");
        assertEquals(opener, ui.focusOwner());
        assertFalse(opener.getPseudoClassStates().contains(ring));
    }

    private void press(Node node) {
        ui.run(() -> node.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 1, 1, 1, 1,
                MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true,
                false, true, null)));
    }

    // Going back from the code and on again, with another password: the same code, and it opens.
    @Test
    void theCodeDoesNotChangeWhileTheSettingUpLastsAndOpensTheData() {
        String code = ui.firstStartUpToCode("usuaria", PASSWORD);
        ui.click("Atrás");
        ui.click("Atrás");
        ui.click("Continuar");
        String other = "otra frase de prueba";
        ui.type(1, other);
        ui.type(2, other);
        ui.click("Continuar");
        Label shown = ui.first(Label.class, label -> label.getStyleClass().contains("codigo"));
        assertEquals(code, shown.getText());

        ui.confirmCode(code);
        ui.click("Usar esta carpeta");
        ui.click("Cerrar sesión");

        // The former password does not open; the new one does.
        ui.type(0, "usuaria");
        ui.type(1, PASSWORD);
        ui.click("Entrar");
        assertEquals(SessionController.State.LOGIN, ui.state());
        ui.type(1, other);
        ui.click("Entrar");
        assertEquals(SessionController.State.OPEN, ui.state());
        ui.click("Cerrar sesión");

        // And so does the code.
        ui.click("¿Olvidó su contraseña?");
        ui.type(0, code);
        ui.type(1, "una tercera frase");
        ui.type(2, "una tercera frase");
        ui.click("Entrar");
        assertEquals(SessionController.State.OPEN, ui.state());
    }

    @Test
    void whatIsSelectedHasABarAtTheLeft() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Inicio");
        TableRow<?> row = ui.first(TableRow.class, one -> !one.isEmpty());
        ui.run(() -> row.getTableView().getSelectionModel().select(row.getIndex()));
        var fills = ui.first(TableRow.class, one -> one.isSelected()).getBackground().getFills();
        assertAll(
                () -> assertEquals(3, fills.size()),
                () -> assertEquals(Color.web("#243B8F"), fills.get(1).getFill()),
                () -> assertEquals(new Insets(0, 0, 1, 0), fills.get(1).getInsets()),
                () -> assertEquals(new Insets(0, 0, 1, 4), fills.get(2).getInsets()));
    }

    @Test
    void theListOfPatientsAndTheResultsOfTheSearchHaveTheBarToo() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        ui.type(0, "Ficticia");
        Button result = ui.first(Button.class,
                button -> button.getText().startsWith("Ficticia Prueba, Paciente,"));
        ui.focus(result);
        assertBar(result.getBackground().getFills());

        ui.click("+ Agendar cita");
        ui.type(3, "Ejemplo");
        ListView<?> matches = ui.first(ListView.class, list -> true);
        ui.run(() -> matches.getSelectionModel().select(0));
        assertBar(ui.first(ListCell.class, cell -> cell.isSelected()).getBackground()
                .getFills());
    }

    // The primary colour under the ground, which leaves 4 px of it at the left.
    private static void assertBar(List<BackgroundFill> fills) {
        assertAll(
                () -> assertEquals(Color.web("#243B8F"), fills.get(0).getFill()),
                () -> assertEquals(4, fills.get(1).getInsets().getLeft()));
    }

    @Test
    void theFocusGoesBackToWhatOpenedTheDialog() {
        install();
        ui.click("Agenda");
        Button opener = ui.first(Button.class, button -> "+ Agendar cita".equals(button.getText()));
        ui.focus(opener);
        ui.click("+ Agendar cita");
        ui.click("Cancelar");
        assertEquals(opener, ui.focusOwner());

        // Also after a question that gave way to the form again.
        ui.focus(opener);
        ui.click("+ Agendar cita");
        ui.choose("Paciente nuevo");
        ui.type(3, "Nombre A Medias");
        ui.escape();
        ui.click("Volver");
        ui.escape();
        ui.click("Descartar");
        assertEquals(opener, ui.focusOwner());
    }

    @Test
    void aConfirmationAsksAndNamesWhatWillBeDone() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        long appointment = ui.appointmentId(4);
        ui.run(() -> ui.shell.main().showDetail(appointment));
        String[][] questions = {
            {"Cancelar cita", "¿Cancelar la cita?", "Cancelar la cita"},
            {"Realizada", "¿Marcar como realizada?", "Marcar como realizada"},
            {"No se presentó", "¿Marcar que no se presentó?", "Marcar que no se presentó"}};
        for (String[] question : questions) {
            ui.click(question[0]);
            assertTrue(ui.text().contains(question[1]), ui.text());
            Button back = ui.first(Button.class, button -> "Volver".equals(button.getText()));
            assertTrue(back.getStyleClass().contains("primario"));
            Button verb = ui.first(Button.class, button -> question[2].equals(button.getText()));
            assertFalse(verb.getStyleClass().contains("primario"));
            ui.click("Volver");
        }
    }

    @Test
    void theCodeIsOutOfSightWhileItsGroupsAreAskedFor() {
        String code = ui.firstStartUpToCode("usuaria", PASSWORD);
        Label shown = ui.first(Label.class, label -> label.getStyleClass().contains("codigo"));
        assertEquals("Monospaced", shown.getFont().getFamily());
        assertFalse(ui.text().contains("Escriba el grupo"));
        assertTrue(ui.text().contains("Al terminar esta configuración ya no se vuelve a mostrar."),
                ui.text());

        ui.click("Ya lo anoté");
        assertFalse(ui.text().contains(code), ui.text());
        assertTrue(ui.text().contains("Escriba el grupo"));

        ui.click("Atrás");
        assertTrue(ui.text().contains(code));
    }

    @Test
    void theWaitIsSaidInMinutesAndSeconds() {
        assertEquals("Demasiados intentos. Podrá intentarlo de nuevo en 14:32.",
                Messages.waiting(Duration.ofSeconds(14 * 60 + 32)));
        assertEquals("Demasiados intentos. Podrá intentarlo de nuevo en 00:05.",
                Messages.waiting(Duration.ofMillis(4200)));
        assertEquals("", Messages.waiting(Duration.ZERO));
    }

    @Test
    void onlyTheCardThatOpensSomethingIsAButton() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Inicio");
        List<Node> cards = UiDriver.fx(() -> List.copyOf(
                ui.shell.scene().getRoot().lookupAll(".indicadora")));
        assertEquals(4, cards.size());
        assertEquals(1, cards.stream().filter(Button.class::isInstance).count());
        cards.stream().filter(VBox.class::isInstance).forEach(card -> {
            assertEquals(AccessibleRole.TEXT, card.getAccessibleRole());
            assertFalse(card.isFocusTraversable());
        });
        assertEquals(List.of("Citas de hoy: 4", "Citas pendientes: 2",
                "Próxima cita: 10:00 con Paciente"), cards.stream()
                .filter(VBox.class::isInstance)
                .map(Node::getAccessibleText).sorted().toList());
    }

    @Test
    void aListWithoutAnyPatientSaysSo() {
        install();
        ui.click("Pacientes");
        assertTrue(ui.text().contains("Todavía no hay pacientes."), ui.text());
    }

    @Test
    void aSearchThatMatchesNoPatientSaysSo() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Pacientes");
        ui.type(0, "Nadie");
        assertTrue(ui.text().contains("Ningún paciente coincide con la búsqueda."), ui.text());
    }

    @Test
    void anEmptyListOfArchivedPatientsSaysSo() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Pacientes");
        ui.select(1);
        assertTrue(ui.text().contains("No hay pacientes archivados."), ui.text());
    }

    @Test
    void aSearchOfTheAgendaWithNothingPendingSaysSo() {
        install();
        ui.fillWithMadeUpData();
        ui.click("Agenda");
        ui.type(0, "Nadie");
        assertTrue(ui.text().contains("Ningún paciente con ese nombre tiene citas pendientes."),
                ui.text());
    }

    // Patients by surname "Apellido 01", "Apellido 02"…, all with "Buscada" in their name.
    private List<Long> patientsToSearch(int count) {
        return ui.onWorker(() -> {
            var patients = ui.contextForTests().clinic().patients();
            var ids = new ArrayList<Long>();
            for (int i = 1; i <= count; i++) {
                ids.add(patients.createIncomplete("Buscada %02d".formatted(i),
                        "555-000-%04d".formatted(i)).id());
            }
            return ids;
        });
    }

    private void schedule(List<Long> patients) {
        ui.onWorker(() -> {
            var appointments = ui.contextForTests().clinic().appointments();
            LocalDateTime first = LocalDateTime.now(ui.clock).plusDays(1).withHour(9)
                    .withMinute(0).withSecond(0).withNano(0);
            for (int i = 0; i < patients.size(); i++) {
                appointments.schedule(patients.get(i), first.plusDays(i));
            }
            return null;
        });
    }

    @Test
    void theSearchOfTheAgendaLooksAmongAllThePatientsThatMatch() {
        install();
        List<Long> ids = patientsToSearch(12);
        schedule(List.of(ids.getLast()));
        ui.click("Agenda");
        ui.type(0, "Buscada");
        assertTrue(ui.text().contains("Buscada 12, "), ui.text());
        assertFalse(ui.text().contains("tiene citas pendientes"), ui.text());
        assertFalse(ui.text().contains("Hay más citas"), ui.text());
    }

    @Test
    void theSearchOfTheAgendaShowsEightAppointmentsAndSaysThereAreMore() {
        install();
        schedule(patientsToSearch(9));
        ui.click("Agenda");
        ui.type(0, "Buscada");
        long listed = UiDriver.fx(() -> ui.shell.scene().getRoot()
                .lookupAll(".resultados .renglon").stream().count());
        assertEquals(8, listed);
        assertTrue(ui.text().contains("Hay más citas; escriba más del nombre para acotar."),
                ui.text());
        ui.type(0, "Buscada 09");
        assertFalse(ui.text().contains("Hay más citas"), ui.text());
    }

    @Test
    void anEmptyListOfActivePatientsWithArchivedOnesSaysSo() {
        install();
        List<Long> ids = patientsToSearch(1);
        ui.onWorker(() -> {
            ui.contextForTests().clinic().patients().archive(ids.getFirst(), false);
            return null;
        });
        ui.click("Pacientes");
        assertTrue(ui.text().contains("No hay pacientes activos."), ui.text());
    }

    @Test
    void theNoticeOfASmallScreenSaysWhatToDo() {
        ui.close();
        ui = new UiDriver(temporary.resolve("chica"),
                app.sayab.ui.common.WindowFit.of(0, 0, 1180, 620), false);
        assertTrue(ui.text().contains("Esta pantalla es pequeña para Sayab y algunas partes"
                + " pueden no verse."), ui.text());
    }
}
