package app.sayab.ui;

import app.sayab.AppLog;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.concurrent.Task;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;

/** Shows a PDF inside the application, rendering its pages off the JavaFX thread. */
final class DocumentView extends VBox {

    private static final Logger LOG = Logger.getLogger(DocumentView.class.getName());
    private static final float DPI = 144;
    private static final double PAGE_WIDTH = 620;

    private final ReadOnlyBooleanWrapper finished = new ReadOnlyBooleanWrapper();

    DocumentView(String name, Path file) {
        getStyleClass().add("document");
        Label title = new Label(name);
        title.getStyleClass().add("section-title");

        StackPane content = new StackPane(new ProgressIndicator());
        content.getStyleClass().add("table-card");
        VBox.setVgrow(content, Priority.ALWAYS);
        getChildren().addAll(title, content);

        Task<List<Image>> render = new Task<>() {
            @Override
            protected List<Image> call() throws IOException {
                return render(file);
            }
        };
        render.setOnSucceeded(event -> {
            VBox pages = new VBox();
            pages.getStyleClass().add("pages");
            for (Image image : render.getValue()) {
                ImageView page = new ImageView(image);
                page.setPreserveRatio(true);
                page.setSmooth(true);
                page.setFitWidth(PAGE_WIDTH);
                pages.getChildren().add(page);
            }
            ScrollPane scroll = new ScrollPane(pages);
            scroll.setFitToWidth(true);
            content.getChildren().setAll(scroll);
            finished.set(true);
        });
        render.setOnFailed(event -> {
            AppLog.failure(LOG, "Document could not be shown", render.getException());
            content.getChildren().setAll(new Label("No se pudo mostrar el documento."));
            finished.set(true);
        });
        new Thread(render, "pdf-render").start();
    }

    ReadOnlyBooleanProperty finishedProperty() {
        return finished.getReadOnlyProperty();
    }

    private static List<Image> render(Path file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            PDFRenderer renderer = new PDFRenderer(document);
            List<Image> pages = new ArrayList<>();
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                BufferedImage page = renderer.renderImageWithDPI(i, DPI);
                pages.add(SwingFXUtils.toFXImage(page, null));
            }
            return pages;
        }
    }
}
