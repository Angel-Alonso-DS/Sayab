package app.sayab.ui.agenda;

import app.sayab.clinic.Appointments;
import app.sayab.clinic.Patients;
import app.sayab.ui.agenda.ScheduleModel.Field;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.TimeInput;
import app.sayab.ui.common.Widgets;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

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
        matches.getStyleClass().add("lista-pacientes");
        matches.setPrefHeight(120);
        var hint = Widgets.label("", "secundario");
        // Nothing while a search is on its way.
        hint.textProperty().bind(Bindings.createStringBinding(() -> {
            if (model.query.get().isBlank()) {
                return "Escriba el nombre o el teléfono del paciente.";
            }
            return model.noMatch.get() ? "Ningún paciente coincide con la búsqueda. Elija"
                    + " «Paciente nuevo» para registrarlo." : "";
        }, model.query, model.noMatch));
        hint.setWrapText(true);
        hint.setTextAlignment(TextAlignment.CENTER);
        matches.setPlaceholder(hint);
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
        var invalid = model.invalid;
        VBox search = Widgets.column(
                Widgets.checked("Buscar por nombre o teléfono", Widgets.field(model.query),
                        invalid, Field.PATIENT, "Elija un paciente de la lista."),
                matches,
                Widgets.bound(model.selected.map(p -> "Elegido: " + Labels.name(p.data())),
                        "subtitulo"));
        VBox create = Widgets.column(
                Widgets.checked("Nombre", Widgets.field(model.name), invalid,
                        Field.NAME, "Falta este dato."),
                Widgets.checked("Teléfono", Widgets.field(model.phone), invalid,
                        Field.PHONE, "Falta este dato."));
        search.visibleProperty().bind(model.newPatient.not());
        search.managedProperty().bind(model.newPatient.not());
        create.visibleProperty().bind(model.newPatient);
        create.managedProperty().bind(model.newPatient);
        VBox form = Widgets.column(
                Widgets.row(Widgets.checked("Fecha", Widgets.date(model.day), invalid,
                        Field.DATE, Widgets.dateReason(model.day)),
                        timeField(Widgets.checked("Hora", Widgets.time(model.clock), invalid,
                                Field.TIME, "Falta este dato."), model.clock)),
                Widgets.row(existing, fresh), search, create,
                Widgets.bound(model.error, "error"),
                Widgets.row(Widgets.button("Cancelar", close),
                        Widgets.primary("Agendar", model::save, busy)));
        Node content = Widgets.scroll(form);
        // Esc and a click outside ask first if something was typed.
        Runnable[] reopen = new Runnable[1];
        Runnable dismiss = () -> {
            if (model.dirty()) {
                overlay.askToDiscard(reopen[0], close);
            } else {
                close.run();
            }
        };
        reopen[0] = () -> overlay.show(560, dismiss,
                Widgets.label("Agendar cita", "titulo-dialogo"), content);
        model.duplicates.addListener((ListChangeListener<String>) change -> {
            if (!model.duplicates.isEmpty()) {
                // The question is shown in place of the form, which comes back afterwards.
                overlay.ask("Posible paciente repetido",
                        "Ya hay un paciente con el mismo nombre y teléfono: "
                                + String.join("; ", model.duplicates) + ".",
                        new Overlay.Choice("Revisar", () -> {
                            model.review();
                            reopen[0].run();
                        }),
                        new Overlay.Choice("Agendar de todos modos", () -> {
                            reopen[0].run();
                            model.saveDespiteDuplicates();
                        }));
            }
        });
        reopen[0].run();
    }

    public static void detail(DetailModel model, Overlay overlay, ObservableBooleanValue busy,
            Runnable close) {
        VBox body = new VBox(12);
        Runnable[] reopen = new Runnable[1];
        Runnable dismiss = () -> {
            if (model.edited()) {
                overlay.askToDiscard(reopen[0], close);
            } else {
                close.run();
            }
        };
        reopen[0] = () -> overlay.show(620, dismiss, body);
        Runnable fill = () -> {
            Appointments.Appointment appointment = model.appointment.get();
            if (appointment == null) {
                return;
            }
            body.getChildren().setAll(
                    Widgets.label(model.name.get(), "titulo-dialogo"),
                    Widgets.label("Teléfono: " + model.phone.get()),
                    Widgets.label(Formats.date(appointment.start().toLocalDate()) + ", de "
                            + Formats.time(appointment.start()) + " a "
                            + Formats.time(appointment.end())),
                    Widgets.state(appointment.status()));
            if (model.pending()) {
                var reschedule = Widgets.button("Reprogramar", model::reschedule);
                var cancel = Widgets.button("Cancelar cita", () -> confirm(overlay, reopen[0],
                        "¿Cancelar la cita?", "El horario queda libre.", "Cancelar la cita",
                        model::cancel), "peligro");
                var missed = Widgets.button("No se presentó", () -> confirm(overlay, reopen[0],
                        "¿Marcar que no se presentó?", "Después no se puede cambiar.",
                        "Marcar que no se presentó", model::markMissed));
                var done = Widgets.button("Realizada", () -> confirm(overlay, reopen[0],
                        "¿Marcar como realizada?", "Después no se puede cambiar.",
                        "Marcar como realizada", model::markDone));
                for (var button : new javafx.scene.control.Button[] {
                    reschedule, cancel, missed, done}) {
                    button.disableProperty().bind(busy);
                }
                // By the top, so that a reason under the time moves nothing beside it.
                VBox day = Widgets.titled("Nueva fecha", Widgets.date(model.day));
                day.getChildren().add(Widgets.bound(model.day.error, "error"));
                HBox when = Widgets.row(day,
                        timeField(Widgets.titled("Nueva hora", Widgets.time(model.clock)),
                                model.clock),
                        Widgets.titled(" ", reschedule));
                when.setAlignment(Pos.TOP_LEFT);
                body.getChildren().addAll(group(when), group(Widgets.row(done, missed)),
                        group(Widgets.row(cancel)));
            }
            HBox end = Widgets.row(Widgets.button("Cerrar", close, "terciario"));
            end.setAlignment(Pos.CENTER_RIGHT);
            body.getChildren().addAll(Widgets.bound(model.error, "error"), end);
        };
        model.appointment.addListener((observed, old, now) -> fill.run());
        reopen[0].run();
    }

    private static VBox timeField(VBox field, TimeInput input) {
        field.getChildren().add(Widgets.bound(input.error, "error"));
        return field;
    }

    // Apart from what does something else, by a line above.
    private static HBox group(HBox row) {
        row.getStyleClass().add("grupo");
        return row;
    }

    private static void confirm(Overlay overlay, Runnable reopen, String title, String text,
            String verb, Runnable action) {
        overlay.ask(title, text,
                new Overlay.Choice("Volver", reopen),
                new Overlay.Choice(verb, () -> {
                    reopen.run();
                    action.run();
                }));
    }
}
