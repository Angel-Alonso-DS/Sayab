package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.StatusStyle;
import app.sayab.ui.common.Widgets;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;

/** The agenda of our own (design §5): a click opens or schedules; nothing is dragged. */
public final class AgendaView {

    static final double PIXELS_PER_MINUTE = 1.2;
    private static final double HOURS_WIDTH = 56;
    private static final double NARROW = 48;

    private final AgendaModel model;
    private final Consumer<LocalDateTime> schedule;
    private final LongConsumer detail;
    private final Pane grid = new Pane();
    private final Pane header = new Pane();
    private final ScrollPane scroll = new ScrollPane(grid);
    private final Text title = new Text();
    private boolean placeScroll = true;
    private LocalDateTime drawn;

    public AgendaView(AgendaModel model, Consumer<LocalDateTime> schedule, LongConsumer detail) {
        this.model = model;
        this.schedule = schedule;
        this.detail = detail;
    }

    public Node node() {
        ToggleGroup group = new ToggleGroup();
        RadioButton week = new RadioButton("Semana");
        RadioButton day = new RadioButton("Día");
        week.setToggleGroup(group);
        day.setToggleGroup(group);
        (model.weekly.get() ? week : day).setSelected(true);
        week.setOnAction(e -> {
            placeScroll = true;
            model.weekly.set(true);
        });
        day.setOnAction(e -> {
            placeScroll = true;
            model.weekly.set(false);
        });
        title.getStyleClass().add("subtitulo");
        grid.getStyleClass().add("rejilla");
        header.setMinHeight(28);
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        scroll.viewportBoundsProperty().addListener((observed, old, now) -> draw());
        model.shown.addListener((observed, old, now) -> draw());
        grid.setOnMouseClicked(event -> {
            AgendaModel.Shown shown = model.shown.get();
            if (shown == null || event.getButton() != MouseButton.PRIMARY
                    || !event.isStillSincePress() || event.getX() < HOURS_WIDTH) {
                return;
            }
            int column = (int) ((event.getX() - HOURS_WIDTH) / columnWidth(shown.grid()));
            if (column < shown.grid().days()) {
                schedule.accept(shown.grid().slotAt(column, event.getY(), PIXELS_PER_MINUTE));
            }
        });
        var bar = Widgets.row(
                Widgets.button("‹ Anterior", () -> {
                    placeScroll = true;
                    model.previous();
                }),
                Widgets.button("Hoy", () -> {
                    placeScroll = true;
                    model.today();
                }),
                Widgets.button("Siguiente ›", () -> {
                    placeScroll = true;
                    model.next();
                }),
                title, week, day,
                Widgets.button("Agendar cita", () -> schedule.accept(
                        model.anchor.get().atTime(9, 0)), "primario"));
        bar.setAlignment(Pos.CENTER_LEFT);
        draw();
        return new VBox(8, bar, Widgets.bound(model.error, "error"), header, scroll);
    }

    /** Called every second, so that the line of the time moves. */
    public void tick() {
        if (drawn != null && !drawn.equals(model.now().truncatedTo(ChronoUnit.MINUTES))) {
            draw();
        }
    }

    private double columnWidth(AgendaLayout.Grid layout) {
        double width = scroll.getViewportBounds().getWidth();
        return Math.max(60, (width - HOURS_WIDTH) / layout.days());
    }

    private void draw() {
        grid.getChildren().clear();
        header.getChildren().clear();
        title.setText(model.title());
        AgendaModel.Shown shown = model.shown.get();
        if (shown == null) {
            return;
        }
        AgendaLayout.Grid layout = shown.grid();
        double column = columnWidth(layout);
        double width = HOURS_WIDTH + column * layout.days();
        double height = (layout.endMinute() - layout.startMinute()) * PIXELS_PER_MINUTE;
        grid.setMinHeight(height);
        grid.setPrefHeight(height);
        LocalDateTime now = model.now();
        long today = ChronoUnit.DAYS.between(layout.firstDay(), now.toLocalDate());
        boolean currentDays = today >= 0 && today < layout.days();
        if (currentDays) {
            Rectangle wash = new Rectangle(HOURS_WIDTH + today * column, 0, column, height);
            wash.getStyleClass().add("columna-hoy");
            grid.getChildren().add(wash);
        }
        for (int minute = layout.startMinute(); minute <= layout.endMinute(); minute += 60) {
            double y = layout.y(minute, PIXELS_PER_MINUTE);
            line(HOURS_WIDTH, y, width, y);
            if (minute < layout.endMinute()) {
                Text hour = new Text(8, y + 14, Formats.time(LocalTime.of(minute / 60, 0)));
                hour.getStyleClass().add("hueco-hora");
                grid.getChildren().add(hour);
            }
        }
        for (int day = 0; day < layout.days(); day++) {
            double x = HOURS_WIDTH + day * column;
            line(x, 0, x, height);
            var date = layout.firstDay().plusDays(day);
            Text name = new Text(x + 6, 18, Formats.dayName(date) + " " + date.getDayOfMonth());
            name.getStyleClass().add("subtitulo");
            header.getChildren().add(name);
        }
        for (AgendaLayout.Block block : layout.blocks()) {
            grid.getChildren().add(block(shown, block, column));
        }
        drawn = now.truncatedTo(ChronoUnit.MINUTES);
        int minuteNow = now.getHour() * 60 + now.getMinute();
        if (currentDays && minuteNow >= layout.startMinute() && minuteNow <= layout.endMinute()) {
            double y = layout.y(minuteNow, PIXELS_PER_MINUTE);
            Line hand = new Line(HOURS_WIDTH + today * column, y,
                    HOURS_WIDTH + (today + 1) * column, y);
            hand.getStyleClass().add("linea-ahora");
            hand.setMouseTransparent(true);
            grid.getChildren().add(hand);
        }
        if (placeScroll && scroll.getViewportBounds().getHeight() > 0) {
            placeScroll = false;
            int minute = layout.openingMinute(model.now());
            double viewport = scroll.getViewportBounds().getHeight();
            // Half an hour above, so that what matters is not stuck to the edge.
            double y = layout.y(minute, PIXELS_PER_MINUTE) - 30 * PIXELS_PER_MINUTE;
            Platform.runLater(() -> scroll.setVvalue(
                    height <= viewport ? 0 : Math.clamp(y / (height - viewport), 0, 1)));
        }
    }

    private void line(double x1, double y1, double x2, double y2) {
        Line line = new Line(x1, y1, x2, y2);
        line.getStyleClass().add("linea");
        grid.getChildren().add(line);
    }

    private Node block(AgendaModel.Shown shown, AgendaLayout.Block block, double column) {
        Appointments.Appointment appointment = block.appointment();
        double x = HOURS_WIDTH + (block.day() + block.left()) * column + 1;
        double y = shown.grid().y(block.startMinute(), PIXELS_PER_MINUTE) + 1;
        double width = block.width() * column - 2;
        double height = shown.grid().height(block, PIXELS_PER_MINUTE) - 2;

        VBox box = new VBox();
        box.getStyleClass().addAll("cita", StatusStyle.block(appointment.status()));
        place(box, x, y, width, height, appointment.id());
        // In a strip there is no room for the name: the state is written along it.
        if (width < NARROW) {
            box.getStyleClass().add("cita-estrecha");
            Text state = new Text(Labels.status(appointment.status()));
            state.getStyleClass().add("texto-franja");
            state.setRotate(-90);
            box.getChildren().add(new javafx.scene.Group(state));
            return box;
        }
        Label text = new Label(Formats.time(appointment.start()) + " "
                + shown.names().get(appointment.id()));
        text.getStyleClass().add("texto-cita");
        text.setEllipsisString("…");
        text.setMinWidth(0);
        text.setMaxWidth(Math.max(20, width - 12));
        if (appointment.status() == Appointments.Status.MISSED) {
            SVGPath slash = new SVGPath();
            slash.setContent("M2 10 L10 2");
            slash.getStyleClass().add("icono-ausente");
            Circle circle = new Circle(6, 6, 6);
            circle.getStyleClass().add("icono-ausente");
            text.setGraphic(new javafx.scene.Group(circle, slash));
        }
        box.getChildren().add(text);
        return box;
    }

    private void place(VBox box, double x, double y, double width, double height, long id) {
        box.setMinSize(width, height);
        box.setPrefSize(width, height);
        box.setMaxSize(width, height);
        box.setClip(new Rectangle(width, height));
        box.relocate(x, y);
        box.setOnMouseClicked(event -> {
            event.consume();
            if (event.getButton() == MouseButton.PRIMARY && event.isStillSincePress()) {
                detail.accept(id);
            }
        });
    }
}
