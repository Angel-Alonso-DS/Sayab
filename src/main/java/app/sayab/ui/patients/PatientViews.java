package app.sayab.ui.patients;

import app.sayab.clinic.Patients;
import app.sayab.ui.common.Formats;
import app.sayab.ui.common.Labels;
import app.sayab.ui.common.Overlay;
import app.sayab.ui.common.Tables;
import app.sayab.ui.common.Widgets;
import app.sayab.ui.patients.PatientFormModel.Field;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongFunction;
import javafx.beans.value.ObservableBooleanValue;
import javafx.collections.ListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Button;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The screens of patients: list (P-04), registration (P-06) and summary (P-08). */
public final class PatientViews {

    private PatientViews() {
    }

    public static Node list(PatientsModel model, LongConsumer open, Runnable register,
            LongFunction<Runnable> schedule) {
        TextField search = Widgets.field(model.query);
        search.setPromptText("Buscar por nombre o teléfono");
        HBox.setHgrow(search, Priority.ALWAYS);
        var filter = Widgets.choice(List.of(Patients.Filter.values()), model.filter,
                chosen -> chosen == Patients.Filter.ACTIVE ? "Activos" : "Archivados");
        filter.setMinWidth(140);

        var totals = Widgets.label("", "subtitulo");
        totals.textProperty().bind(model.counts.map(counts -> "Total: " + counts.total()
                + "   |   Activos: " + counts.active()
                + "   |   Archivados: " + counts.archived()));
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);

        HBox pages = Widgets.row();
        pages.setSpacing(6);
        Runnable number = () -> showPages(model, pages);
        model.page.addListener((observed, old, now) -> number.run());
        model.total.addListener((observed, old, now) -> number.run());
        number.run();

        TableView<Patients.Patient> table = Tables.of(model.rows,
                patient -> open.accept(patient.id()), "");
        ((Label) table.getPlaceholder()).textProperty().bind(model.empty);
        Tables.drawn(table, "Nombre", 420, patient -> {
            HBox name = Widgets.row(Widgets.label(Labels.name(patient.data())));
            if (patient.state() == Patients.State.INCOMPLETE) {
                name.getChildren().add(Widgets.label(Labels.state(patient.state()),
                        "secundario"));
            }
            return name;
        });
        Tables.column(table, "Edad", 70, model::age);
        // Notes arrive in P7.
        Tables.column(table, "Última consulta", 160, patient -> "—");
        Tables.drawn(table, "Acción", 150, patient ->
                patient.state() == Patients.State.ARCHIVED ? null
                        : Widgets.button("+ Agendar cita", schedule.apply(patient.id()),
                                "enlace"));
        // An archived patient has no action: the column goes with them.
        table.getColumns().getLast().visibleProperty()
                .bind(model.filter.isNotEqualTo(Patients.Filter.ARCHIVED));

        return Widgets.page(Widgets.column(
                Widgets.row(totals, gap,
                        Widgets.button("+ Nuevo paciente", register, "primario")),
                Widgets.row(search, filter, pages),
                Widgets.bound(model.error, "error"),
                table));
    }

    // Numbers of page as buttons, the current one filled.
    private static void showPages(PatientsModel model, HBox pages) {
        pages.getChildren().clear();
        int current = model.page.get();
        Button before = Widgets.button("◂", model::previous);
        before.getStyleClass().add("flecha-pagina");
        before.setAccessibleText("Página anterior");
        before.setDisable(current == 0);
        pages.getChildren().add(before);
        for (int number : PatientsModel.numbers(current, model.pages())) {
            Button button = Widgets.button(Integer.toString(number + 1),
                    () -> model.goTo(number), "pagina");
            if (number == current) {
                button.getStyleClass().add("vista-activa");
            }
            pages.getChildren().add(button);
        }
        Button after = Widgets.button("▸", model::next);
        after.getStyleClass().add("flecha-pagina");
        after.setAccessibleText("Página siguiente");
        after.setDisable(current + 1 >= model.pages());
        pages.getChildren().add(after);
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
        add(grid, 0, Widgets.checked("Nombre(s)",
                Widgets.field(model.givenNames), invalid, Field.GIVEN_NAMES, "Falta este dato."));
        add(grid, 1, Widgets.checked("Teléfono", Widgets.field(model.phone),
                invalid, Field.PHONE, "Falta este dato."));
        VBox[] optional = {
            Widgets.checked("Apellido paterno (al menos uno)",
                    Widgets.field(model.paternalSurname), invalid, Field.SURNAME,
                    "Escriba al menos un apellido."),
            Widgets.checked("Apellido materno (al menos uno)",
                    Widgets.field(model.maternalSurname), invalid, Field.SURNAME,
                    "Escriba al menos un apellido."),
            Widgets.checked("Sexo", Widgets.options(
                    List.of(Patients.Sex.values()), model.sex, Labels::sex),
                    invalid, Field.SEX, "Falta este dato."),
            Widgets.checked("Fecha de nacimiento", Widgets.date(model.birth),
                    invalid, Field.BIRTH_DATE, Widgets.dateReason(model.birth)),
            Widgets.checked("Tipo de sangre", Widgets.choice(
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
                        new Overlay.Choice("Guardar de todos modos",
                                model::saveDespiteDuplicates));
            }
        });
        HBox kind = Widgets.row(all, minimum);
        kind.setVisible(!model.completing());
        kind.setManaged(!model.completing());
        // What is wrong is said at the top, and brought into sight: the button is at the bottom.
        ScrollPane page = Widgets.page(Widgets.column(
                Widgets.bound(model.error, "error"), kind,
                Widgets.label("Todos los campos son obligatorios salvo los marcados.",
                        "secundario"),
                grid,
                Widgets.row(Widgets.button("Cancelar", cancel),
                        Widgets.primary("Guardar paciente", model::save, busy))));
        model.error.addListener((observed, old, now) -> {
            if (now != null) {
                page.setVvalue(0);
            }
        });
        return page;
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
                        ? "—" : values[i][1], "dato"), 1, i);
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
                    Widgets.label("Citas pendientes", "subtitulo", "seccion"),
                    lines(model.pendingAppointments, "No tiene citas pendientes."),
                    Widgets.label("Notas por cerrar", "subtitulo", "seccion"),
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
        return Widgets.page(Widgets.column(Widgets.bound(model.error, "error"), body));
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
        values.forEach(value -> box.getChildren().add(Widgets.label(value, "lista")));
        if (values.isEmpty()) {
            box.getChildren().add(Widgets.label(none, "secundario"));
        }
        return box;
    }
}
