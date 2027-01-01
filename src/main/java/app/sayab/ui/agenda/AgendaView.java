package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.StatusStyle;
import app.sayab.ui.common.Widgets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;

/** The agenda of our own (design §5): a click opens or schedules; nothing is dragged. */
public final class AgendaView {

    static final double PIXELS_PER_MINUTE = 1.2;
    private static final double HOURS_WIDTH = 56;
    private static final double NARROW = 48;
    private static final double OPENING_MARGIN = 20;
    // The side panel, by the width of the page: window widths of 1280 and 1200 (design §4.3).
    private static final double WIDE_PAGE = 920;
    private static final double SMALL_PAGE = 840;
    private static final double COMPUTED = Region.USE_COMPUTED_SIZE;

    private final AgendaModel model;
    private final Consumer<LocalDateTime> schedule;
    private final LongConsumer detail;
    private final Pane grid = new Pane();
    private final Pane header = new Pane();
    private final ScrollPane scroll = new ScrollPane(grid);
    private final Text title = new Text();
    private boolean placeScroll = true;
    private LocalDateTime drawn;
    private Node node;
    private SearchBox search;

    public AgendaView(AgendaModel model, Consumer<LocalDateTime> schedule, LongConsumer detail) {
        this.model = model;
        this.schedule = schedule;
        this.detail = detail;
    }

    /** Built once and kept: the model outlives the page. */
    public Node node() {
        if (node == null) {
            node = build();
        }
        model.query.set("");
        placeScroll = true;
        draw();
        return node;
    }

    private Node build() {
        Button week = Widgets.button("Semana", () -> {
            placeScroll = true;
            model.weekly.set(true);
        });
        Button day = Widgets.button("Día", () -> {
            placeScroll = true;
            model.weekly.set(false);
        });
        Runnable views = () -> {
            week.getStyleClass().remove("vista-activa");
            day.getStyleClass().remove("vista-activa");
            (model.weekly.get() ? week : day).getStyleClass().add("vista-activa");
        };
        model.weekly.addListener((observed, old, now) -> views.run());
        views.run();
        Button previous = Widgets.button("◂", () -> {
            placeScroll = true;
            model.previous();
        }, "flecha");
        previous.setAccessibleText("Anterior");
        Button next = Widgets.button("▸", () -> {
            placeScroll = true;
            model.next();
        }, "flecha");
        next.setAccessibleText("Siguiente");
        title.getStyleClass().add("rango");

        grid.getStyleClass().add("rejilla");
        header.getStyleClass().add("cabecera");
        header.setMinHeight(34);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("desplazable");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox framed = new VBox(header, scroll);
        framed.getStyleClass().add("rejilla-marco");
        VBox.setVgrow(framed, Priority.ALWAYS);
        scroll.viewportBoundsProperty().addListener((observed, old, now) -> draw());
        // Every load, and not only one with other data: the mark of a search must be drawn.
        model.shown.addListener((InvalidationListener) observed -> draw());
        model.highlighted.addListener((observed, old, now) -> placeScroll = true);
        grid.setOnMouseClicked(event -> {
            AgendaModel.Shown shown = model.shown.get();
            // The click that closed the results schedules nothing.
            if (shown == null || search.justClosed() || event.getButton() != MouseButton.PRIMARY
                    || !event.isStillSincePress() || event.getX() < HOURS_WIDTH) {
                return;
            }
            int column = (int) ((event.getX() - HOURS_WIDTH) / columnWidth(shown.grid()));
            if (column < shown.grid().days()) {
                schedule.accept(shown.grid().slotAt(column, event.getY(), PIXELS_PER_MINUTE));
            }
        });

        FlowPane bar = new FlowPane(6, 8, week, day, previous, title, next,
                Widgets.button("Hoy", () -> {
                    placeScroll = true;
                    model.today();
                }),
                Widgets.button("+ Agendar cita", () -> schedule.accept(
                        model.anchor.get().atTime(9, 0)), "primario"));
        bar.getStyleClass().add("barra-agenda");

        SearchBox search = search();
        VBox left = new VBox(10, search, bar, Widgets.bound(model.error, "error"), framed);
        left.setMinWidth(0);
        VBox panel = SidePanel.of(model, detail);
        ScrollPane side = Widgets.scroll(panel);
        BorderPane page = new BorderPane(left);
        page.setMinWidth(0);
        page.widthProperty().addListener((observed, old, now) -> place(page, side,
                now.doubleValue()));
        page.setRight(side);
        search.closeFrom(page);
        this.search = search;
        draw();
        return page;
    }

    // At the side while there is room; under the grid in a smaller window.
    private static void place(BorderPane page, ScrollPane side, double width) {
        boolean below = width < SMALL_PAGE;
        double wanted = width < WIDE_PAGE ? 260 : 280;
        side.setPrefWidth(below ? COMPUTED : wanted);
        side.setMinWidth(below ? 0 : wanted);
        side.setPrefHeight(below ? 220 : COMPUTED);
        if (below && page.getBottom() != side) {
            page.setRight(null);
            page.setBottom(side);
        } else if (!below && page.getRight() != side) {
            page.setBottom(null);
            page.setRight(side);
        }
        BorderPane.setMargin(side, new Insets(below ? 12 : 0, 0, 0,
                below ? 0 : 16));
    }

    private SearchBox search() {
        TextField box = Widgets.field(model.query);
        box.setPromptText("Buscar la cita de un paciente…");
        VBox results = new VBox();
        results.setFillWidth(true);
        Runnable fill = () -> {
            results.getChildren().clear();
            model.found.forEach(entry -> {
                Button row = Widgets.button(entry.name() + ", "
                        + Formats.date(entry.start().toLocalDate()) + " a las "
                        + Formats.time(entry.start()), () -> model.choose(entry), "renglon");
                row.setMaxWidth(Double.MAX_VALUE);
                row.setMinWidth(0);
                if (entry.appointmentId() == model.highlighted.get()) {
                    row.getStyleClass().add("elegido");
                }
                results.getChildren().add(row);
            });
            if (model.moreFound.get()) {
                Label more = Widgets.label(
                        "Hay más citas; escriba más del nombre para acotar.", "secundario");
                more.setWrapText(true);
                results.getChildren().add(more);
            }
            if (model.nothingFound.get()) {
                Label none = Widgets.label(
                        "Ningún paciente con ese nombre tiene citas pendientes.", "secundario");
                none.setWrapText(true);
                results.getChildren().add(none);
            }
        };
        model.found.addListener((ListChangeListener<AgendaModel.Entry>) change -> fill.run());
        model.nothingFound.addListener((observed, old, now) -> fill.run());
        fill.run();
        return new SearchBox(box, results);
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
        header.getChildren().add(heading(8, "Hora"));
        for (int day = 0; day < layout.days(); day++) {
            double x = HOURS_WIDTH + day * column;
            line(x, 0, x, height);
            LocalDate date = layout.firstDay().plusDays(day);
            String name = Formats.dayName(date);
            header.getChildren().add(heading(x + 8,
                    (layout.days() > 1 ? name.substring(0, 2) : name) + " "
                            + date.getDayOfMonth()));
        }
        Node marked = null;
        int markedMinute = 0;
        for (AgendaLayout.Block block : layout.blocks()) {
            Node drawnBlock = block(shown, block, column);
            if (block.appointment().id() == model.highlighted.get()) {
                drawnBlock.getStyleClass().add("cita-resaltada");
                marked = drawnBlock;
                markedMinute = block.startMinute();
            }
            grid.getChildren().add(drawnBlock);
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
            double viewport = scroll.getViewportBounds().getHeight();
            int minute = marked != null ? markedMinute : layout.openingMinute(now);
            double top = layout.openingTop(minute, OPENING_MARGIN, viewport, PIXELS_PER_MINUTE);
            Platform.runLater(() -> scroll.setVvalue(
                    height <= viewport ? 0 : top / (height - viewport)));
        }
    }

    private static Text heading(double x, String text) {
        Text heading = new Text(x, 22, text);
        heading.getStyleClass().add("dia-cabecera");
        return heading;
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
        String patient = shown.names().get(appointment.id());
        box.setAccessibleText(Formats.time(appointment.start()) + " " + patient + ", "
                + Labels.status(appointment.status()));
        // A cancelled one beside another is a strip: a dashed edge, and who it was on hovering.
        if (appointment.status() == Appointments.Status.CANCELLED
                && (block.width() <= AgendaLayout.STRIP || width < NARROW)) {
            box.getStyleClass().add("cita-estrecha");
            Tooltip.install(box, new Tooltip("Cancelada: "
                    + Formats.time(appointment.start()) + ", " + patient));
            return box;
        }
        Tooltip.install(box, new Tooltip(patient));
        String time = Formats.time(appointment.start());
        // In a week the columns are narrow: the time on one line and the name on the next.
        Label first = line(model.weekly.get() ? time : time + " " + patient, width);
        if (appointment.status() == Appointments.Status.MISSED) {
            first.setGraphic(Widgets.missedIcon());
        }
        box.getChildren().add(first);
        if (model.weekly.get()) {
            box.getChildren().add(line(patient, width));
        }
        return box;
    }

    // One line of a block: cut with an ellipsis, never wrapped.
    private static Label line(String text, double width) {
        Label line = new Label(text);
        line.getStyleClass().add("texto-cita");
        line.setEllipsisString("…");
        line.setMinWidth(0);
        line.setMaxWidth(Math.max(20, width - 8));
        return line;
    }

    private void place(VBox box, double x, double y, double width, double height, long id) {
        box.setMinSize(width, height);
        box.setPrefSize(width, height);
        box.setMaxSize(width, height);
        box.setClip(new Rectangle(width, height));
        box.relocate(x, y);
        box.setFocusTraversable(true);
        box.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                event.consume();
                detail.accept(id);
            }
        });
        box.setOnMouseClicked(event -> {
            event.consume();
            if (event.getButton() == MouseButton.PRIMARY && event.isStillSincePress()) {
                detail.accept(id);
            }
        });
    }
}
