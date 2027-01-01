package app.sayab.ui.home;

import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.Tables;
import app.sayab.ui.common.Widgets;
import java.util.function.LongConsumer;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Home (P-03), after the official design. */
public final class HomeView {

    /** Where Home leads. */
    public record Actions(LongConsumer appointment, LongConsumer patient, Runnable schedule,
            Runnable register, Overlay overlay) {
    }

    private static final double TALLEST_CARD = 160;

    private HomeView() {
    }

    public static Node of(HomeModel model, Actions actions) {
        VBox notices = new VBox(8);
        model.notices.addListener((ListChangeListener<String>) change -> showNotices(model,
                notices));
        showNotices(model, notices);

        TableView<HomeModel.Visit> today = Tables.of(model.today,
                visit -> actions.appointment().accept(visit.appointmentId()),
                "No hay citas hoy.");
        Tables.column(today, "Paciente", 220, HomeModel.Visit::name);
        Tables.column(today, "Teléfono", 130, HomeModel.Visit::phone);
        Tables.column(today, "Hora", 60, HomeModel.Visit::time);
        Tables.drawn(today, "Estado", 130, visit -> Widgets.state(visit.status()));

        // It takes what the rest of the page leaves, with at least two rows.
        Tables.fillHeight(today, 2);

        TableView<HomeModel.Recent> recent = Tables.of(model.recent,
                patient -> actions.patient().accept(patient.patientId()),
                "Todavía no hay pacientes.");
        Tables.column(recent, "Nombre", 240, HomeModel.Recent::name);
        Tables.column(recent, "Teléfono", 130, HomeModel.Recent::phone);
        Tables.column(recent, "Edad", 60, HomeModel.Recent::age);
        Tables.column(recent, "Sexo", 100, HomeModel.Recent::sex);
        // Notes arrive in P7.
        Tables.column(recent, "Última consulta", 130, patient -> "—");

        // The notices stand over the day and not over the cards: the table gives them the room.
        VBox visits = new VBox(4, notices, heading("Agenda de hoy",
                Widgets.button("+ Agendar cita", actions.schedule(), "primario")), today);
        HBox.setHgrow(visits, Priority.ALWAYS);
        visits.setMinWidth(0);

        Button drafts = indicator("Notas por cerrar",
                Bindings.size(model.drafts).asString(), () -> showDrafts(model, actions));
        VBox indicators = new VBox(2,
                indicator("Próxima cita", model.next, null),
                indicator("Citas pendientes", model.pending.asString(), null),
                indicator("Citas de hoy", model.visits.asString(), null),
                drafts);
        indicators.setMinWidth(190);
        indicators.setPrefWidth(190);

        VBox latest = new VBox(4, heading("Últimos pacientes",
                Widgets.button("+ Nuevo paciente", actions.register(), "primario")), recent);
        HBox day = new HBox(20, visits, indicators);
        VBox.setVgrow(day, Priority.ALWAYS);
        VBox page = new VBox(4, Widgets.bound(model.error, "error"), day, latest);
        page.getStyleClass().add("inicio");
        ScrollPane scroll = Widgets.page(page);
        // As tall as the window while it fits; the page scrolls only when even that is too much.
        scroll.setFitToHeight(true);
        return scroll;
    }

    private static HBox heading(String title, Button action) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        return Widgets.row(Widgets.label(title, "subtitulo", "seccion"), gap, action);
    }

    // With nothing to open it is only a card.
    private static Button indicator(String title, ObservableValue<String> value,
            Runnable action) {
        // The name, above and smaller than what it counts.
        Button card = Widgets.button("", action == null ? () -> { } : action, "indicadora");
        card.textProperty().bind(value);
        card.setGraphic(new Label(title));
        card.setContentDisplay(ContentDisplay.TOP);
        // The line of Baloo 2 has room to spare below its letters.
        card.setGraphicTextGap(-3);
        card.accessibleTextProperty().bind(value.map(text -> title + ": " + text));
        card.setAlignment(Pos.CENTER);
        card.setMaxWidth(Double.MAX_VALUE);
        card.setMinWidth(0);
        // The column is short of room before the cards are: they keep both lines.
        // One line each, and a long name ends in "...": a second line would not fit. The table
        // beside it has the name in full.
        card.setMinHeight(Region.USE_PREF_SIZE);
        // The four share the height of the day beside them, up to a size that is still a card.
        card.setMaxHeight(TALLEST_CARD);
        VBox.setVgrow(card, Priority.ALWAYS);
        if (action == null) {
            card.setFocusTraversable(false);
            card.setMouseTransparent(true);
        }
        return card;
    }

    private static void showNotices(HomeModel model, VBox notices) {
        notices.getChildren().clear();
        notices.setManaged(!model.notices.isEmpty());
        if (model.notices.isEmpty()) {
            return;
        }
        VBox texts = new VBox(4);
        model.notices.forEach(text -> texts.getChildren().add(Widgets.label(text)));
        HBox.setHgrow(texts, Priority.ALWAYS);
        texts.setAlignment(Pos.CENTER_LEFT);
        HBox band = Widgets.row(texts,
                Widgets.button("Entendido", model.notices::clear));
        band.getStyleClass().add("aviso");
        notices.getChildren().add(band);
    }

    private static void showDrafts(HomeModel model, Actions actions) {
        Overlay overlay = actions.overlay();
        VBox list = new VBox(8);
        model.drafts.forEach(draft -> list.getChildren().add(Widgets.row(
                Widgets.button(draft.name(), () -> {
                    overlay.close();
                    actions.patient().accept(draft.patientId());
                }, "enlace"),
                Widgets.label(draft.kind() + " del " + draft.since()))));
        if (model.drafts.isEmpty()) {
            list.getChildren().add(Widgets.label("No hay notas por cerrar.", "secundario"));
        }
        overlay.show(520, overlay::close,
                Widgets.label("Notas por cerrar", "titulo-dialogo"), Widgets.scroll(list),
                Widgets.button("Cerrar", overlay::close));
    }
}
