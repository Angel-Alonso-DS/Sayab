package app.sayab.ui;

import app.sayab.db.ClinicData;
import java.nio.file.Path;
import java.time.LocalDate;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

/** Side menu, header and the current screen, following the composition of the visual guide. */
final class MainView extends BorderPane {

    enum Screen {
        PATIENT("Paciente", "M8 8a4 4 0 1 0 0-8 4 4 0 0 0 0 8zm0 2c-4 0-8 2-8 5v1h16v-1"
                + "c0-3-4-5-8-5z"),
        AGENDA("Agenda", "M3 0h2v2h6V0h2v2h3v14H0V2h3zM2 6v8h12V6z"),
        DOCUMENT("Documento", "M2 0h8l4 4v12H2zM9 1.5V5h3.5zM4 8h8v1.5H4zm0 3h8v1.5H4z");

        private final String title;
        private final String icon;

        Screen(String title, String icon) {
            this.title = title;
            this.icon = icon;
        }
    }

    private final ClinicData data;
    private final Path dataDirectory;
    private final LocalDate today;
    private final Label title = new Label();
    private final StackPane container = new StackPane();
    private final ToggleGroup menu = new ToggleGroup();
    private final VBox entries = new VBox();

    MainView(ClinicData data, Path dataDirectory, LocalDate today) {
        this.data = data;
        this.dataDirectory = dataDirectory;
        this.today = today;

        Label product = new Label("Sayab");
        product.getStyleClass().add("product-name");
        entries.getStyleClass().add("menu-entries");
        for (Screen screen : Screen.values()) {
            entries.getChildren().add(entry(screen));
        }
        VBox sidebar = new VBox(product, entries);
        sidebar.getStyleClass().add("side-menu");
        setLeft(sidebar);

        title.getStyleClass().add("screen-title");
        Label user = new Label(data.doctorName());
        user.getStyleClass().add("screen-title");
        Region space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(title, space, user);
        header.getStyleClass().add("header");

        container.getStyleClass().add("screen-container");
        VBox.setVgrow(container, Priority.ALWAYS);
        VBox center = new VBox(header, container);
        // Lets the screens shrink with the window instead of overflowing it.
        container.setMinHeight(0);
        center.setMinHeight(0);
        center.getStyleClass().add("content-area");
        setCenter(center);

        show(Screen.AGENDA);
    }

    /** Shows a screen and returns it. */
    Node show(Screen screen) {
        menu.getToggles().stream()
                .filter(toggle -> toggle.getUserData() == screen)
                .forEach(toggle -> toggle.setSelected(true));
        title.setText(screen.title);
        ClinicData.Patient patient = data.patients().getFirst();
        Node view = switch (screen) {
            case AGENDA -> new AgendaView(data, today);
            case PATIENT -> new PatientView(data, patient, today);
            case DOCUMENT -> document();
        };
        container.getChildren().setAll(view);
        return view;
    }

    private Node document() {
        ClinicData.StoredDocument document = data.documents().getFirst();
        Path file = dataDirectory.resolve(document.path()).normalize();
        if (!file.startsWith(dataDirectory.normalize())) {
            throw new IllegalStateException("Document outside the data directory");
        }
        return new DocumentView(document.name(), file);
    }

    private ToggleButton entry(Screen screen) {
        SVGPath icon = new SVGPath();
        icon.setContent(screen.icon);
        icon.getStyleClass().add("menu-icon");
        ToggleButton button = new ToggleButton(screen.title, icon);
        button.getStyleClass().add("menu-entry");
        button.setToggleGroup(menu);
        button.setUserData(screen);
        button.setMaxWidth(Double.MAX_VALUE);
        button.setOnAction(event -> show(screen));
        return button;
    }
}
