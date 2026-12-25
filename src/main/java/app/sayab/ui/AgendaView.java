package app.sayab.ui;

import app.sayab.db.ClinicData;
import com.calendarfx.model.Calendar;
import com.calendarfx.model.CalendarSource;
import com.calendarfx.model.Entry;
import com.calendarfx.view.DateControl;
import com.calendarfx.view.DayViewBase;
import com.calendarfx.view.DetailedDayView;
import com.calendarfx.view.DetailedWeekView;
import com.calendarfx.view.WeekDayHeaderView;
import com.calendarfx.view.YearMonthView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.time.temporal.WeekFields;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Weekly and daily agenda. Read only: the proof of concept does not edit appointments. */
final class AgendaView extends HBox {

    private static final LocalTime FIRST_HOUR = LocalTime.of(7, 0);
    private static final LocalTime LAST_HOUR = LocalTime.of(19, 0);
    // Set explicitly: left to CalendarFX, the time scale and the grid get different heights.
    private static final double HOUR_HEIGHT = 48;
    private static final double WEEK_HEADER_HEIGHT = 42;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("H:mm");

    private final DetailedWeekView week = new DetailedWeekView();
    private final DetailedDayView day = new DetailedDayView();
    private final Label period = new Label();
    private final ToggleButton weekButton = new ToggleButton("Semana");
    private final ToggleButton dayButton = new ToggleButton("Día");
    private final LocalDate today;
    private LocalDate shown;

    AgendaView(ClinicData data, LocalDate today) {
        this.today = today;
        this.shown = today;
        getStyleClass().add("agenda");

        Map<Long, ClinicData.Patient> patients = data.patients().stream()
                .collect(Collectors.toMap(ClinicData.Patient::id, Function.identity()));
        configure(week, source(data, patients, ClinicData.Patient::surname));
        configure(day, source(data, patients, ClinicData.Patient::fullName));
        configureWeek();
        day.setShowAgendaView(false);
        day.setShowAllDayView(false);
        configureDay(day.getDayView());
        day.getTimeScaleView().setTimeFormatter(TIME);
        configureDay(day.getTimeScaleView());

        VBox calendarColumn = new VBox(toolbar(), calendarCard());
        calendarColumn.getStyleClass().add("calendar-column");
        HBox.setHgrow(calendarColumn, Priority.ALWAYS);
        // Scrolls on its own, so that today's list stays reachable in a short window.
        ScrollPane side = new ScrollPane(sideColumn(data, patients));
        side.getStyleClass().add("side-scroll");
        side.setFitToWidth(true);
        side.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        side.setMinWidth(Region.USE_PREF_SIZE);
        // Without these the agenda keeps its full height and overflows the window, leaving the
        // afternoon out of reach.
        side.setMinHeight(0);
        calendarColumn.setMinHeight(0);
        setMinHeight(0);
        getChildren().addAll(calendarColumn, side);
        show(false);
    }

    /** Switches between the daily and the weekly view. */
    void show(boolean daily) {
        (daily ? dayButton : weekButton).setSelected(true);
        week.setVisible(!daily);
        day.setVisible(daily);
        refresh();
    }

    private HBox toolbar() {
        ToggleGroup group = new ToggleGroup();
        weekButton.setToggleGroup(group);
        dayButton.setToggleGroup(group);
        weekButton.getStyleClass().add("view-toggle");
        dayButton.getStyleClass().add("view-toggle");
        weekButton.setMinWidth(Region.USE_PREF_SIZE);
        dayButton.setMinWidth(Region.USE_PREF_SIZE);
        weekButton.setOnAction(event -> show(false));
        dayButton.setOnAction(event -> show(true));

        Button previous = arrow("◀", -1);
        Button next = arrow("▶", 1);
        period.getStyleClass().add("period");
        HBox navigation = new HBox(previous, period, next);
        navigation.getStyleClass().add("period-navigation");
        HBox.setHgrow(navigation, Priority.ALWAYS);

        HBox toolbar = new HBox(weekButton, dayButton, navigation);
        toolbar.getStyleClass().add("agenda-toolbar");
        return toolbar;
    }

    private Button arrow(String text, int direction) {
        Button button = new Button(text);
        button.getStyleClass().add("arrow-button");
        button.setOnAction(event -> {
            shown = dayButton.isSelected()
                    ? shown.plusDays(direction) : shown.plusWeeks(direction);
            refresh();
        });
        return button;
    }

    private StackPane calendarCard() {
        Label corner = new Label("Hora");
        corner.getStyleClass().add("hour-header");
        corner.visibleProperty().bind(week.visibleProperty());
        StackPane.setAlignment(corner, Pos.TOP_LEFT);
        StackPane card = new StackPane(week, day, corner);
        // Never taller than the hours shown: CalendarFX would stretch the grid of the day view
        // but not its time scale.
        double hours = (LAST_HOUR.getHour() - FIRST_HOUR.getHour()) * HOUR_HEIGHT;
        week.setMaxHeight(WEEK_HEADER_HEIGHT + hours);
        day.setMaxHeight(hours);
        week.setMinHeight(0);
        day.setMinHeight(0);
        card.setMinHeight(0);
        // The scroll bar only shows when the hours do not fit; the wheel scrolls them.
        week.showScrollBarProperty().bind(
                week.heightProperty().lessThan(WEEK_HEADER_HEIGHT + hours - 1));
        day.showScrollBarProperty().bind(day.heightProperty().lessThan(hours - 1));
        StackPane.setAlignment(week, Pos.TOP_CENTER);
        StackPane.setAlignment(day, Pos.TOP_CENTER);
        card.getStyleClass().add("table-card");
        VBox.setVgrow(card, Priority.ALWAYS);
        return card;
    }

    private VBox sideColumn(ClinicData data, Map<Long, ClinicData.Patient> patients) {
        YearMonthView month = new YearMonthView();
        month.setWeekFields(WeekFields.ISO);
        month.setToday(today);
        month.setDate(today);
        month.setShowWeekNumbers(false);
        month.setShowTodayButton(false);
        month.setShowUsageColors(false);
        month.setShowYearArrows(false);
        month.getStyleClass().add("table-card");

        Button thisWeek = new Button("Ver esta semana");
        thisWeek.getStyleClass().add("accent-button");
        thisWeek.setMaxWidth(Double.MAX_VALUE);
        thisWeek.setOnAction(event -> {
            shown = today;
            show(false);
        });

        Label title = new Label("Citas de hoy");
        title.getStyleClass().add("section-title");
        VBox list = new VBox(title);
        list.getStyleClass().add("today-list");
        List<ClinicData.Appointment> appointments = data.appointments().stream()
                .filter(a -> a.date().equals(today)).toList();
        for (ClinicData.Appointment appointment : appointments) {
            Label row = new Label(TIME.format(appointment.start()) + "  "
                    + patients.get(appointment.patientId()).fullName());
            row.getStyleClass().add("today-row");
            row.setMaxWidth(Double.MAX_VALUE);
            list.getChildren().add(row);
        }
        if (appointments.isEmpty()) {
            list.getChildren().add(new Label("Sin citas"));
        }

        VBox column = new VBox(month, thisWeek, list);
        column.getStyleClass().add("side-column");
        column.setAlignment(Pos.TOP_CENTER);
        return column;
    }

    private void refresh() {
        week.setDate(shown);
        day.setDate(shown);
        period.setText(dayButton.isSelected()
                ? Formats.date(shown) : Formats.monthAndYear(shown));
    }

    private void configureWeek() {
        week.setAdjustToFirstDayOfWeek(true);
        week.setShowAllDayView(false);
        configureDay(week.getWeekView());
        week.getTimeScaleView().setTimeFormatter(TIME);
        configureDay(week.getTimeScaleView());

        DateTimeFormatter header = new DateTimeFormatterBuilder()
                .appendText(ChronoField.DAY_OF_WEEK, Map.of(1L, "Lu", 2L, "Ma", 3L, "Mi",
                        4L, "Ju", 5L, "Vi", 6L, "Sa", 7L, "Do"))
                .appendLiteral(' ')
                .appendValue(ChronoField.DAY_OF_MONTH)
                .toFormatter(Formats.LOCALE);
        week.getWeekDayHeaderView().setCellFactory(view -> {
            WeekDayHeaderView.WeekDayHeaderCell cell = new WeekDayHeaderView.WeekDayHeaderCell(view);
            cell.setFormatter(header);
            return cell;
        });
    }

    private void configureDay(DayViewBase view) {
        view.setStartTime(FIRST_HOUR);
        view.setEndTime(LAST_HOUR);
        view.setEarlyLateHoursStrategy(DayViewBase.EarlyLateHoursStrategy.HIDE);
        view.setHoursLayoutStrategy(DayViewBase.HoursLayoutStrategy.FIXED_HOUR_HEIGHT);
        view.setHourHeight(HOUR_HEIGHT);
        // By default the views scroll to the current time when they are first shown.
        view.setRequestedTime(FIRST_HOUR);
        view.setEnableCurrentTimeMarker(false);
        view.setEnableCurrentTimeCircle(false);
    }

    private void configure(DateControl control, CalendarSource source) {
        control.setWeekFields(WeekFields.ISO);
        control.setEnableHyperlinks(false);
        control.setToday(today);
        control.getCalendarSources().setAll(source);
        // Disable every built-in way of creating, editing or inspecting entries. CalendarFX
        // looks for a writable calendar before it calls the entry factory, and warns with a
        // dialog if there is none (one per mouse movement while dragging). Handing it a read
        // only calendar makes it give up silently.
        Calendar<Void> nowhere = new Calendar<>();
        nowhere.setReadOnly(true);
        control.setDefaultCalendarProvider(dateControl -> nowhere);
        control.setEntryFactory(parameter -> null);
        control.setEntryDetailsCallback(parameter -> null);
        control.setDateDetailsCallback(parameter -> null);
        control.setContextMenuCallback(parameter -> null);
        control.setEntryContextMenuCallback(parameter -> null);
        control.setEntryEditPolicy(parameter -> false);
    }

    /** One calendar per status, so that each status has its own style classes. */
    private static CalendarSource source(ClinicData data,
            Map<Long, ClinicData.Patient> patients,
            Function<ClinicData.Patient, String> title) {
        Map<String, Calendar<Void>> calendars = new LinkedHashMap<>();
        for (ClinicData.Appointment appointment : data.appointments()) {
            Calendar<Void> calendar = calendars.computeIfAbsent(appointment.status(), status -> {
                Calendar<Void> created = new Calendar<>(Formats.appointmentStatus(status));
                created.setStyle(status);
                return created;
            });
            Entry<Void> entry =
                    new Entry<>(title.apply(patients.get(appointment.patientId())));
            entry.setInterval(appointment.date().atTime(appointment.start()),
                    appointment.date().atTime(appointment.end()));
            calendar.addEntry(entry);
        }
        calendars.values().forEach(calendar -> calendar.setReadOnly(true));
        CalendarSource source = new CalendarSource("Citas");
        source.getCalendars().setAll(calendars.values());
        return source;
    }
}
