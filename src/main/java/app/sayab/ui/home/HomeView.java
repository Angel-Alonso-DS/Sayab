package app.sayab.ui.home;

import app.sayab.ui.common.Labels;
import app.sayab.ui.common.StatusStyle;
import app.sayab.ui.common.Widgets;
import java.util.function.LongConsumer;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Home (P-03). */
public final class HomeView {

    private HomeView() {
    }

    public static Node of(HomeModel model, LongConsumer openAppointment,
            LongConsumer openPatient) {
        VBox notices = new VBox(8);
        VBox today = new VBox(10);
        VBox drafts = new VBox(10);
        Runnable fill = () -> {
            notices.getChildren().setAll(model.notices.stream()
                    .map(text -> (Node) Widgets.label(text, "aviso"))
                    .toList());
            today.getChildren().setAll(model.today.stream()
                    .map(visit -> (Node) Widgets.row(
                            Widgets.label(visit.time()),
                            Widgets.button(visit.name(),
                                    () -> openAppointment.accept(visit.appointmentId())),
                            Widgets.status(Labels.status(visit.status()),
                                    StatusStyle.text(visit.status()))))
                    .toList());
            if (model.today.isEmpty()) {
                today.getChildren().add(Widgets.label("No hay citas hoy.", "secundario"));
            }
            drafts.getChildren().setAll(model.drafts.stream()
                    .map(draft -> (Node) Widgets.row(
                            Widgets.button(draft.name(),
                                    () -> openPatient.accept(draft.patientId())),
                            Widgets.label(draft.kind() + " del " + draft.since())))
                    .toList());
            if (model.drafts.isEmpty()) {
                drafts.getChildren().add(Widgets.label("No hay notas por cerrar.",
                        "secundario"));
            }
        };
        ListChangeListener<Object> changed = change -> fill.run();
        model.notices.addListener(changed);
        model.today.addListener(changed);
        model.drafts.addListener(changed);
        fill.run();
        VBox visits = Widgets.card(Widgets.label("Citas de hoy", "subtitulo"), today);
        VBox pending = Widgets.card(Widgets.label("Notas por cerrar", "subtitulo"), drafts);
        HBox.setHgrow(visits, Priority.ALWAYS);
        HBox.setHgrow(pending, Priority.ALWAYS);
        visits.setMaxWidth(Double.MAX_VALUE);
        pending.setMaxWidth(Double.MAX_VALUE);
        return Widgets.scroll(Widgets.column(notices, Widgets.bound(model.error, "error"),
                new HBox(16, visits, pending)));
    }
}
