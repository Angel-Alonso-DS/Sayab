package app.sayab.perf;

import app.sayab.documents.PdfDocument;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.Stage;

/**
 * P7 measurement, one document and one zoom per process. Arguments: the PDF and the pixels per
 * inch. Prints one line of figures.
 */
public final class PdfProbe {

    private static volatile long peakHeap;

    private PdfProbe() {
    }

    public static void main(String[] args) throws Exception {
        byte[] content = Files.readAllBytes(Path.of(args[0]));
        float dpi = Float.parseFloat(args[1]);
        CompletableFuture<ImageView> view = new CompletableFuture<>();
        Platform.startup(() -> {
            ImageView picture = new ImageView();
            Stage stage = new Stage();
            stage.setScene(new Scene(new Group(picture), 1200, 800));
            stage.show();
            view.complete(picture);
        });
        ImageView picture = view.get();
        long before = used();
        Thread sampler = new Thread(() -> {
            while (true) {
                peakHeap = Math.max(peakHeap, heap());
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        sampler.setDaemon(true);
        sampler.start();

        long start = System.nanoTime();
        double[] times;
        double opened;
        double first = 0;
        try (PdfDocument pdf = PdfDocument.open(content)) {
            opened = millis(start);
            times = new double[pdf.pages()];
            for (int page = 0; page < times.length; page++) {
                long from = System.nanoTime();
                Image image = pdf.render(page, dpi);
                CompletableFuture<Void> shown = new CompletableFuture<>();
                Platform.runLater(() -> {
                    picture.setImage(image);
                    // Draws the window now.
                    picture.getScene().snapshot(null);
                    shown.complete(null);
                });
                shown.get();
                times[page] = millis(from);
                if (page == 0) {
                    first = millis(start);
                }
            }
        }
        sampler.interrupt();
        sampler.join();
        long peak = peakHeap;
        CompletableFuture<Void> cleared = new CompletableFuture<>();
        Platform.runLater(() -> {
            picture.setImage(null);
            picture.getScene().snapshot(null);
            cleared.complete(null);
        });
        cleared.get();
        long after = used();
        Arrays.sort(times);
        System.out.printf("pages=%d open=%.0f first=%.0f median=%.0f p95=%.0f max=%.0f"
                + " heapBefore=%.0f heapPeak=%.0f heapAfter=%.0f rssPeak=%.0f%n",
                times.length, opened, first, times[times.length / 2],
                times[(int) Math.ceil(times.length * 0.95) - 1], times[times.length - 1],
                before / 1e6, peak / 1e6, after / 1e6, status("VmHWM") / 1e6);
        Platform.exit();
    }

    private static double millis(long from) {
        return (System.nanoTime() - from) / 1e6;
    }

    private static long heap() {
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    private static long used() throws InterruptedException {
        for (int i = 0; i < 3; i++) {
            System.gc();
            Thread.sleep(100);
        }
        return heap();
    }

    // Linux only; 0 elsewhere.
    private static long status(String field) throws java.io.IOException {
        Path file = Path.of("/proc/self/status");
        if (!Files.exists(file)) {
            return 0;
        }
        return Files.readAllLines(file).stream().filter(line -> line.startsWith(field + ":"))
                .mapToLong(line -> Long.parseLong(line.replaceAll("[^0-9]", "")) * 1024)
                .findFirst().orElse(0);
    }
}
