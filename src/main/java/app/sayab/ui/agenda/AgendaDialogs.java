package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Patients;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.StatusStyle;
import app.sayab.ui.common.Widgets;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;

/** Scheduling (P-17) and the appointment (P-18), as dialogs inside the window. */
public final class AgendaDialogs {

    private AgendaDialogs() {
    }

    public static void schedule(ScheduleModel model, Overlay overlay,
            ObservableBooleanValue busy, Runnable close) {
        ToggleGroup group = new ToggleGroup();
        RadioButton existing = new RadioButton("Paciente registrado");
        RadioButton fresh = new RadioButton("Paciente nuevo");
        existing.setToggleGroup(group);
        fresh.setToggleGroup(group);
        (model.newPatient.get() ? fresh : existing).setSelected(true);
        existing.setOnAction(e -> model.newPatient.set(false));
        fresh.setOnAction(e -> model.newPatient.set(true));

        ListView<Patients.Patient> matches = new ListView<>(model.matches);
        matches.setPrefHeight(120);
        matches.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Patients.Patient patient, boolean empty) {
                super.updateItem(patient, empty);
                setText(empty || patient == null ? null
                        : Labels.name(patient.data()) + " · " + patient.data().phone());
            }
        });
        matches.getSelectionModel().selectedItemProperty()
                .addListener((observed, old, now) -> {
                    if (now != null) {
                        model.selected.set(now);
                    }
                });
        VBox search = Widgets.column(
                Widgets.titled("Buscar por nombre o teléfono", Widgets.field(model.query)),
                matches,
                Widgets.bound(model.selected.map(p -> "Elegido: " + Labels.name(p.data())),
                        "subtitulo"));
        VBox create = Widgets.column(
                Widgets.titled("Nombre", Widgets.field(model.name)),
                Widgets.titled("Teléfono", Widgets.field(model.phone)));
        search.visibleProperty().bind(model.newPatient.not());
        search.managedProperty().bind(model.newPatient.not());
        create.visibleProperty().bind(model.newPatient);
        create.managedProperty().bind(model.newPatient);
        VBox form = Widgets.column(
                Widgets.row(Widgets.titled("Fecha", Widgets.date(model.date)),
                        Widgets.titled("Hora", Widgets.time(model.time))),
                Widgets.row(existing, fresh), search, create,
                Widgets.bound(model.error, "error"),
                Widgets.row(Widgets.button("Cancelar", close),
                        Widgets.primary("Agendar", model::save, busy)));
        Node content = Widgets.scroll(form);
        model.duplicates.addListener((ListChangeListener<String>) change -> {
            if (!model.duplicates.isEmpty()) {
                // The question is shown in place of the form, which comes back afterwards.
                overlay.ask("Posible paciente repetido",
                        "Ya hay un paciente con el mismo nombre y teléfono: "
                                + String.join("; ", model.duplicates) + ".",
                        new Overlay.Choice("Revisar", () -> {
                            model.review();
                            overlay.show(560, Widgets.label("Agendar cita", "titulo-dialogo"), content);
                        }),
                        new Overlay.Choice("Registrar de todos modos", () -> {
                            overlay.show(560, Widgets.label("Agendar cita", "titulo-dialogo"), content);
                            model.saveDespiteDuplicates();
                        }));
            }
        });
        overlay.show(560, Widgets.label("Agendar cita", "titulo-dialogo"), content);
    }

    public static void detail(DetailModel model, Overlay overlay, ObservableBooleanValue busy,
            Runnable close) {
        VBox body = new VBox(12);
        Runnable fill = () -> {
            Appointments.Appointment appointment = model.appointment.get();
            if (appointment == null) {
                return;
            }
            body.getChildren().setAll(
                    Widgets.label(model.name.get(), "titulo-dialogo"),
                    Widgets.label("Teléfono: " + model.phone.get()),
                    Widgets.label(Formats.date(appointment.start().toLocalDate()) + " · "
                            + Formats.time(appointment.start()) + " a "
                            + Formats.time(appointment.end())),
                    Widgets.status(Labels.status(appointment.status()),
                            StatusStyle.text(appointment.status())));
            if (model.pending()) {
                var reschedule = Widgets.button("Reprogramar", model::reschedule);
                var cancel = Widgets.button("Cancelar cita", () -> confirm(overlay, body, close,
                        "Cancelar la cita", "El horario queda libre.", model::cancel));
                var missed = Widgets.button("No se presentó", () -> confirm(overlay, body, close,
                        "No se presentó", "Después no se puede cambiar.", model::markMissed));
                var done = Widgets.button("Realizada", () -> confirm(overlay, body, close,
                        "Marcar como realizada", "Después no se puede cambiar.",
                        model::markDone));
                for (var button : new javafx.scene.control.Button[] {
                    reschedule, cancel, missed, done}) {
                    button.disableProperty().bind(busy);
                }
                body.getChildren().addAll(
                        Widgets.row(Widgets.titled("Nueva fecha", Widgets.date(model.date)),
                                Widgets.titled("Nueva hora", Widgets.time(model.time)),
                                reschedule),
                        Widgets.row(done, missed, cancel));
            }
            body.getChildren().addAll(Widgets.bound(model.error, "error"),
                    Widgets.button("Cerrar", close));
        };
        model.appointment.addListener((observed, old, now) -> fill.run());
        overlay.show(620, body);
    }

    private static void confirm(Overlay overlay, Node body, Runnable close, String title,
            String text, Runnable action) {
        overlay.ask(title, text,
                new Overlay.Choice("Volver", () -> overlay.show(620, body)),
                new Overlay.Choice("Confirmar", () -> {
                    overlay.show(620, body);
                    action.run();
                }));
    }
}
