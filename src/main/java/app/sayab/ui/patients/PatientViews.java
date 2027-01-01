package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.Widgets;
import app.sayab.ui.patients.PatientFormModel.Field;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The screens of patients: list (P-04), registration (P-06) and summary (P-08). */
public final class PatientViews {

    private PatientViews() {
    }

    public static Node list(PatientsModel model, LongConsumer open, Runnable register) {
        TextField search = Widgets.field(model.query);
        search.setPromptText("Buscar por nombre o teléfono");
        search.setPrefWidth(360);
        ToggleGroup group = new ToggleGroup();
        RadioButton active = new RadioButton("Activos");
        RadioButton archived = new RadioButton("Archivados");
        active.setToggleGroup(group);
        archived.setToggleGroup(group);
        (model.filter.get() == Patients.Filter.ACTIVE ? active : archived).setSelected(true);
        active.setOnAction(e -> model.filter.set(Patients.Filter.ACTIVE));
        archived.setOnAction(e -> model.filter.set(Patients.Filter.ARCHIVED));

        TableView<Patients.Patient> table = new TableView<>(model.rows);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.getColumns().add(column("Nombre", 420, p -> Labels.name(p.data())));
        table.getColumns().add(column("Teléfono", 200, p -> p.data().phone()));
        table.getColumns().add(column("Estado", 200, p -> Labels.state(p.state())));
        table.setPlaceholder(Widgets.label("Sin resultados.", "secundario"));
        table.setRowFactory(view -> {
            TableRow<Patients.Patient> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (!row.isEmpty()) {
                    open.accept(row.getItem().id());
                }
            });
            return row;
        });
        table.setOnKeyPressed(e -> {
            Patients.Patient selected = table.getSelectionModel().getSelectedItem();
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER && selected != null) {
                open.accept(selected.id());
            }
        });
        VBox.setVgrow(table, Priority.ALWAYS);
        var pages = Widgets.label("", "secundario");
        pages.textProperty().bind(Bindings.createStringBinding(
                () -> "Página " + (model.page.get() + 1) + " de " + model.pages() + " · "
                        + model.total.get() + " pacientes",
                model.page, model.total));
        return Widgets.column(
                Widgets.row(search, active, archived,
                        Widgets.button("Registrar paciente", register, "primario")),
                Widgets.bound(model.error, "error"),
                table,
                Widgets.row(Widgets.button("Anterior", model::previous),
                        Widgets.button("Siguiente", model::next), pages));
    }

    private static TableColumn<Patients.Patient, String> column(String title, double width,
            Function<Patients.Patient, String> value) {
        TableColumn<Patients.Patient, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setCellValueFactory(
                cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        return column;
    }

    public static Node form(PatientFormModel model, ObservableBooleanValue busy, Overlay overlay,
            Runnable cancel) {
        ToggleGroup group = new ToggleGroup();
        RadioButton all = new RadioButton("Datos completos");
        RadioButton minimum = new RadioButton("Solo nombre y teléfono");
        all.setToggleGroup(group);
        minimum.setToggleGroup(group);
        (model.complete.get() ? all : minimum).setSelected(true);
        all.setOnAction(e -> model.complete.set(true));
        minimum.setOnAction(e -> model.complete.set(false));

        GridPane grid = new GridPane(16, 12);
        var invalid = model.invalid;
        add(grid, 0, Widgets.checked("Nombre(s) (obligatorio)",
                Widgets.field(model.givenNames), invalid, Field.GIVEN_NAMES, "Falta este dato."));
        add(grid, 1, Widgets.checked("Teléfono (obligatorio)", Widgets.field(model.phone),
                invalid, Field.PHONE, "Falta este dato."));
        VBox[] optional = {
            Widgets.checked("Apellido paterno (al menos uno)",
                    Widgets.field(model.paternalSurname), invalid, Field.SURNAME,
                    "Escriba al menos un apellido."),
            Widgets.checked("Apellido materno (al menos uno)",
                    Widgets.field(model.maternalSurname), invalid, Field.SURNAME,
                    "Escriba al menos un apellido."),
            Widgets.checked("Sexo (obligatorio)", Widgets.choice(
                    List.of(Patients.Sex.values()), model.sex, Labels::sex),
                    invalid, Field.SEX, "Falta este dato."),
            Widgets.checked("Fecha de nacimiento (obligatorio)", Widgets.date(model.birth),
                    invalid, Field.BIRTH_DATE, "Escriba una fecha como dd/mm/aaaa."),
            Widgets.checked("Tipo de sangre (obligatorio)", Widgets.choice(
                    List.of(Patients.BloodGroup.values()), model.bloodGroup,
                    Labels::bloodGroup), invalid, Field.BLOOD_GROUP, "Falta este dato."),
            Widgets.titled("CURP (opcional)", Widgets.field(model.curp)),
            Widgets.titled("Correo (opcional)", Widgets.field(model.email)),
            Widgets.titled("Dirección (opcional)", Widgets.field(model.address))};
        for (int i = 0; i < optional.length; i++) {
            grid.add(optional[i], i % 2, 1 + i / 2);
            optional[i].visibleProperty().bind(model.complete);
            optional[i].managedProperty().bind(model.complete);
        }
        model.duplicates.addListener((ListChangeListener<String>) change -> {
            if (!model.duplicates.isEmpty()) {
                overlay.ask("Posible paciente repetido",
                        "Ya hay un paciente con el mismo nombre y teléfono: "
                                + String.join("; ", model.duplicates) + ".",
                        new Overlay.Choice("Revisar", model::review),
                        new Overlay.Choice(model.completing()
                                ? "Guardar de todos modos" : "Registrar de todos modos",
                                model::saveDespiteDuplicates));
            }
        });
        HBox kind = Widgets.row(all, minimum);
        kind.setVisible(!model.completing());
        kind.setManaged(!model.completing());
        return Widgets.scroll(Widgets.column(kind, grid,
                Widgets.bound(model.error, "error"),
                Widgets.row(Widgets.button("Cancelar", cancel),
                        Widgets.primary("Guardar paciente", model::save, busy))));
    }

    private static void add(GridPane grid, int column, VBox box) {
        box.setPrefWidth(360);
        grid.add(box, column, 0);
    }

    public static Node record(PatientRecordModel model, ObservableBooleanValue busy,
            Overlay overlay, Consumer<Patients.Patient> complete, Runnable back) {
        VBox body = new VBox(12);
        Runnable fill = () -> {
            Patients.Patient patient = model.patient.get();
            if (patient == null) {
                body.getChildren().clear();
                return;
            }
            Patients.Data data = patient.data();
            GridPane grid = new GridPane(24, 8);
            String[][] values = {
                {"Teléfono", data.phone()},
                {"Sexo", Labels.sex(data.sex())},
                {"Fecha de nacimiento", Formats.date(data.birthDate())},
                {"Tipo de sangre", Labels.bloodGroup(data.bloodGroup())},
                {"CURP", data.curp()},
                {"Correo", data.email()},
                {"Dirección", data.address()}};
            for (int i = 0; i < values.length; i++) {
                grid.add(Widgets.label(values[i][0], "secundario"), 0, i);
                grid.add(Widgets.label(values[i][1] == null ? "—" : values[i][1].isEmpty()
                        ? "—" : values[i][1]), 1, i);
            }
            boolean archived = patient.state() == Patients.State.ARCHIVED;
            var archive = archived
                    ? Widgets.button("Desarchivar", () -> overlay.ask("Desarchivar paciente",
                            "Volverá a la lista de activos.",
                            new Overlay.Choice("Volver", () -> { }),
                            new Overlay.Choice("Desarchivar", model::unarchive)))
                    : Widgets.button("Archivar", () -> confirmArchive(model, overlay));
            archive.disableProperty().bind(busy);
            body.getChildren().setAll(
                    Widgets.label(Labels.name(data), "titulo"),
                    Widgets.label(Labels.state(patient.state()), "secundario"),
                    grid,
                    Widgets.label("Citas pendientes", "subtitulo"),
                    lines(model.pendingAppointments, "No tiene citas pendientes."),
                    Widgets.label("Notas por cerrar", "subtitulo"),
                    lines(model.openNotes, "No hay notas abiertas."),
                    Widgets.row(Widgets.button("Volver a pacientes", back), archive));
            if (patient.state() == Patients.State.INCOMPLETE) {
                body.getChildren().add(3, Widgets.row(Widgets.button("Completar datos",
                        () -> complete.accept(patient), "primario")));
            }
        };
        model.patient.addListener((observed, old, now) -> fill.run());
        model.pendingAppointments.addListener((ListChangeListener<String>) c -> fill.run());
        model.openNotes.addListener((ListChangeListener<String>) c -> fill.run());
        fill.run();
        return Widgets.scroll(Widgets.column(Widgets.bound(model.error, "error"), body));
    }

    private static void confirmArchive(PatientRecordModel model, Overlay overlay) {
        String text = "No se borra información: el paciente pasa a la lista de archivados.";
        if (model.pendingAppointments.isEmpty()) {
            overlay.ask("Archivar paciente", text,
                    new Overlay.Choice("Volver", () -> { }),
                    new Overlay.Choice("Archivar", () -> model.archive(false)));
        } else {
            overlay.ask("Archivar paciente",
                    text + " Tiene citas pendientes: " + model.pendingAppointments.size() + ".",
                    new Overlay.Choice("Volver", () -> { }),
                    new Overlay.Choice("Archivar y cancelar citas", () -> model.archive(true)),
                    new Overlay.Choice("Archivar sin cancelarlas", () -> model.archive(false)));
        }
    }

    private static Node lines(List<String> values, String none) {
        VBox box = new VBox(4);
        values.forEach(value -> box.getChildren().add(Widgets.label(value)));
        if (values.isEmpty()) {
            box.getChildren().add(Widgets.label(none, "secundario"));
        }
        return box;
    }
}
