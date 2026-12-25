package app.sayab.ui;

import app.sayab.db.ClinicData;
import java.time.LocalDate;
import java.time.Period;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Summary tab of a patient record: personal data and consultations. */
final class PatientView extends VBox {

    PatientView(ClinicData data, ClinicData.Patient patient, LocalDate today) {
        getStyleClass().add("patient");

        Label name = new Label(patient.fullName());
        name.getStyleClass().add("patient-name");
        Label tab = new Label("Resumen");
        tab.getStyleClass().add("record-tab");

        GridPane details = new GridPane();
        details.getStyleClass().add("details-card");
        add(details, 0, 0, "Sexo", sex(patient.sex()));
        add(details, 1, 0, "Fecha de nacimiento", Formats.date(patient.birthDate()));
        add(details, 2, 0, "Edad",
                Period.between(patient.birthDate(), today).getYears() + " años");
        add(details, 0, 1, "Teléfono", patient.phone());
        add(details, 1, 1, "Registro", Formats.date(patient.registeredOn()));

        Label title = new Label("Consultas");
        title.getStyleClass().add("section-title");

        TableView<ClinicData.Consultation> table = new TableView<>(FXCollections
                .observableArrayList(data.consultations().stream()
                        .filter(c -> c.patientId() == patient.id()).toList()));
        table.getColumns().add(column("Fecha", 130,
                c -> Formats.date(LocalDate.parse(c.date().substring(0, 10)))));
        table.getColumns().add(column("Motivo", 250, ClinicData.Consultation::reason));
        table.getColumns().add(column("Diagnóstico", 280, ClinicData.Consultation::diagnosis));
        table.getColumns().add(column("Estado", 90,
                c -> "cerrada".equals(c.status()) ? "Cerrada" : "Abierta"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Sin consultas"));
        VBox.setVgrow(table, Priority.ALWAYS);

        getChildren().addAll(name, new HBox(tab), details, title, table);
    }

    private static void add(GridPane grid, int column, int row, String caption, String value) {
        Label captionLabel = new Label(caption);
        captionLabel.getStyleClass().add("caption");
        grid.add(new VBox(captionLabel, new Label(value)), column, row);
    }

    private static String sex(String code) {
        return switch (code) {
            case "F" -> "Mujer";
            case "M" -> "Hombre";
            default -> "Otro";
        };
    }

    private static TableColumn<ClinicData.Consultation, String> column(String title, double width,
            Function<ClinicData.Consultation, String> value) {
        TableColumn<ClinicData.Consultation, String> column = new TableColumn<>(title);
        column.setCellValueFactory(row -> new ReadOnlyStringWrapper(value.apply(row.getValue())));
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setReorderable(false);
        return column;
    }
}
