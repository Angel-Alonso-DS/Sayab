package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.abort;

import app.sayab.db.ClinicData;
import com.calendarfx.model.Calendar;
import com.calendarfx.view.DateControl;
import com.calendarfx.view.DayEntryView;
import com.calendarfx.view.DayView;
import com.calendarfx.view.DetailedDayView;
import com.calendarfx.view.DetailedWeekView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.event.EventType;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Simulated gestures on the agenda must open no window and change nothing. Needs a display: the
 * test is skipped where JavaFX cannot start.
 */
@Timeout(60)
class AgendaReadOnlyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 11);

    private static Stage stage;
    private static AgendaView agenda;

    @BeforeAll
    @Timeout(60)
    static void showAgenda() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        try {
            Platform.startup(started::countDown);
        } catch (UnsupportedOperationException e) {
            abort("JavaFX cannot start without a display");
        }
        started.await(30, TimeUnit.SECONDS);
        Platform.setImplicitExit(false);

        ClinicData data = new ClinicData("Médica Prueba",
                List.of(new ClinicData.Patient(1, "Paciente Prueba", "Prueba", null, null, null,
                        null)),
                List.of(new ClinicData.Appointment(1, TODAY, LocalTime.of(9, 0),
                        LocalTime.of(10, 0), "programada")),
                List.of(), List.of());
        onFx(() -> {
            agenda = new AgendaView(data, TODAY);
            stage = new Stage();
            stage.setScene(new Scene(agenda, 1100, 800));
            stage.show();
            return null;
        });
        // The calendar builds its entry views in later layout passes.
        Thread.sleep(1500);
    }

    @AfterAll
    static void close() throws Exception {
        if (stage != null) {
            onFx(() -> {
                Window.getWindows().stream().toList().forEach(Window::hide);
                return null;
            });
        }
    }

    @Test
    void weekViewIgnoresEveryGesture() throws Exception {
        assertGesturesDoNothing(false, DetailedWeekView.class);
    }

    @Test
    void dayViewIgnoresEveryGesture() throws Exception {
        assertGesturesDoNothing(true, DetailedDayView.class);
    }

    private static void assertGesturesDoNothing(boolean daily, Class<? extends DateControl> type)
            throws Exception {
        onFx(() -> {
            agenda.show(daily);
            return null;
        });
        Thread.sleep(1000);
        onFx(() -> {
            DateControl control = nodes(agenda, type).getFirst();
            String before = entries(control);
            DayEntryView entry = nodes(control, DayEntryView.class).getFirst();
            DayView column = nodes(control, DayView.class).getFirst();
            // Near the bottom of a column there is no appointment.
            Point2D empty = column.localToScene(column.getWidth() / 2, column.getHeight() - 100);
            Point2D taken = entry.localToScene(entry.getWidth() / 2, entry.getHeight() / 2);

            List<String> opened = new ArrayList<>();
            gesture(opened, "double click on empty space", () -> {
                click(column, empty, 1);
                click(column, empty, 2);
            });
            gesture(opened, "drag on empty space", () -> drag(column, empty));
            gesture(opened, "right click on empty space", () -> rightClick(column, empty));
            gesture(opened, "double click on an appointment", () -> {
                click(entry, taken, 1);
                click(entry, taken, 2);
            });
            gesture(opened, "drag on an appointment", () -> drag(entry, taken));
            gesture(opened, "right click on an appointment", () -> rightClick(entry, taken));

            assertEquals(List.of(), opened);
            assertEquals(before, entries(control));
            return null;
        });
    }

    /** Records how many windows (dialogs or menus) the gesture opened, and closes them. */
    private static void gesture(List<String> opened, String name, Runnable events) {
        events.run();
        List<Window> extra = Window.getWindows().stream().filter(w -> w != stage).toList();
        if (!extra.isEmpty()) {
            opened.add(name + ": " + extra.size());
            extra.forEach(Window::hide);
        }
    }

    private static String entries(DateControl control) {
        StringBuilder text = new StringBuilder();
        for (Calendar<?> calendar : control.getCalendars()) {
            calendar.findEntries(TODAY.minusMonths(1), TODAY.plusMonths(1), ZoneId.systemDefault())
                    .values().forEach(day -> day.forEach(entry -> text.append(entry.getTitle())
                            .append(entry.getInterval()).append('\n')));
        }
        return text.toString();
    }

    private static void click(Node node, Point2D at, int count) {
        mouse(node, MouseEvent.MOUSE_PRESSED, at, count, true);
        mouse(node, MouseEvent.MOUSE_RELEASED, at, count, true);
        mouse(node, MouseEvent.MOUSE_CLICKED, at, count, true);
    }

    private static void drag(Node node, Point2D from) {
        mouse(node, MouseEvent.MOUSE_PRESSED, from, 1, true);
        for (int step = 1; step <= 3; step++) {
            mouse(node, MouseEvent.MOUSE_DRAGGED, from.add(0, 30 * step), 1, false);
        }
        mouse(node, MouseEvent.MOUSE_RELEASED, from.add(0, 90), 1, false);
    }

    private static void mouse(Node node, EventType<MouseEvent> type, Point2D at, int count,
            boolean still) {
        node.fireEvent(new MouseEvent(type, at.getX(), at.getY(), at.getX(), at.getY(),
                MouseButton.PRIMARY, count, false, false, false, false,
                type != MouseEvent.MOUSE_RELEASED, false, false, false, false, still, null));
    }

    private static void rightClick(Node node, Point2D at) {
        node.fireEvent(new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                at.getX(), at.getY(), at.getX(), at.getY(), false, null));
    }

    private static <T> List<T> nodes(Node root, Class<T> type) {
        List<T> found = new ArrayList<>();
        collect(root, type, found);
        return found;
    }

    private static <T> void collect(Node node, Class<T> type, List<T> found) {
        if (!node.isVisible()) {
            return;
        }
        if (type.isInstance(node)) {
            found.add(type.cast(node));
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, type, found));
        }
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }
}
