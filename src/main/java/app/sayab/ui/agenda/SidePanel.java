package app.sayab.ui.agenda;

import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Widgets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.function.LongConsumer;
import javafx.collections.ListChangeListener;
import javafx.geometry.HPos;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The small calendar and the appointments of today, at the side of the grid. */
final class SidePanel {

    private static final List<String> DAYS = List.of("Lu", "Ma", "Mi", "Ju", "Vi", "Sá", "Do");

    private SidePanel() {
    }

    static VBox of(AgendaModel model, LongConsumer detail) {
        Label month = Widgets.label("", "subtitulo", "seccion");
        Button before = Widgets.button("‹", model::previousMonth, "flecha");
        before.setAccessibleText("Mes anterior");
        Button after = Widgets.button("›", model::nextMonth, "flecha");
        after.setAccessibleText("Mes siguiente");
        HBox heading = Widgets.row(before, gap(), month, gap(), after);

        GridPane calendar = new GridPane();
        calendar.getStyleClass().add("minicalendario");
        for (int i = 0; i < 7; i++) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100.0 / 7);
            column.setHalignment(HPos.CENTER);
            calendar.getColumnConstraints().add(column);
        }
        Runnable days = () -> {
            month.setText(Formats.month(model.month.get()));
            fill(model, calendar);
        };
        model.month.addListener((observed, old, now) -> days.run());
        model.anchor.addListener((observed, old, now) -> days.run());
        days.run();

        Button week = Widgets.button("Ver esta semana", model::thisWeek, "vista-activa");
        week.setMaxWidth(Double.MAX_VALUE);

        VBox today = new VBox();
        Runnable list = () -> {
            today.getChildren().clear();
            model.todays.forEach(entry -> {
                Button row = Widgets.button(
                        Formats.time(entry.start()) + " " + entry.name(),
                        () -> detail.accept(entry.appointmentId()), "renglon");
                row.setMaxWidth(Double.MAX_VALUE);
                row.setMinWidth(0);
                today.getChildren().add(row);
            });
            if (model.todays.isEmpty()) {
                today.getChildren().add(Widgets.label("No hay citas hoy.", "secundario"));
            }
        };
        model.todays.addListener((ListChangeListener<AgendaModel.Entry>) change -> list.run());
        list.run();

        Label title = Widgets.label("Citas de hoy", "subtitulo", "seccion");
        title.setMaxWidth(Double.MAX_VALUE);
        title.setAlignment(Pos.CENTER);
        return new VBox(8, heading, calendar, week, title, today);
    }

    private static Region gap() {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        return gap;
    }

    private static void fill(AgendaModel model, GridPane calendar) {
        calendar.getChildren().clear();
        for (int i = 0; i < 7; i++) {
            calendar.add(Widgets.label(DAYS.get(i), "dia-nombre"), i, 0);
        }
        YearMonth month = model.month.get();
        LocalDate today = model.now().toLocalDate();
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int number = 1; number <= month.lengthOfMonth(); number++) {
            LocalDate date = month.atDay(number);
            Button day = Widgets.button(Integer.toString(number), () -> model.pick(date), "dia");
            day.setMinWidth(0);
            day.setMaxWidth(Double.MAX_VALUE);
            day.setAccessibleText(Formats.date(date));
            if (date.equals(today)) {
                day.getStyleClass().add("hoy");
            }
            if (date.equals(model.anchor.get())) {
                day.getStyleClass().add("elegido");
            }
            int cell = offset + number - 1;
            calendar.add(day, cell % 7, 1 + cell / 7);
        }
    }
}
