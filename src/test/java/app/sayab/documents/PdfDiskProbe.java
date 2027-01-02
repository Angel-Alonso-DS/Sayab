package app.sayab.documents;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;

/**
 * Run by {@code PdfDocumentTest} in its own process, whose temporary and home directories are
 * empty ones. Renders the given files and prints every file that appears in either directory,
 * also one that is removed at once. Arguments: the PDF files.
 */
public final class PdfDiskProbe {

    private static final String CONTROL = "control";

    private PdfDiskProbe() {
    }

    public static void main(String[] args) throws Exception {
        Path temporary = Path.of(System.getProperty("java.io.tmpdir"));
        Path home = Path.of(System.getProperty("user.home"));
        Platform.startup(() -> { });
        try (WatchService watcher = FileSystems.getDefault().newWatchService()) {
            temporary.register(watcher, StandardWatchEventKinds.ENTRY_CREATE);
            home.register(watcher, StandardWatchEventKinds.ENTRY_CREATE);
            for (String file : args) {
                byte[] content = Files.readAllBytes(Path.of(file));
                try (PdfDocument pdf = PdfDocument.open(content)) {
                    for (int page = 0; page < pdf.pages(); page++) {
                        pdf.render(page, 192);
                    }
                    System.out.println("rendered " + pdf.pages());
                }
            }
            // The control: a file that lives for an instant is still seen.
            Files.delete(Files.createFile(temporary.resolve(CONTROL)));
            List<String> created = events(watcher);
            System.out.println("control " + created.remove(CONTROL));
            created.forEach(name -> System.out.println("created " + name));
        }
        Platform.exit();
    }

    private static List<String> events(WatchService watcher)
            throws InterruptedException, IOException {
        List<String> names = new ArrayList<>();
        WatchKey key = watcher.poll(30, TimeUnit.SECONDS);
        while (key != null) {
            for (WatchEvent<?> event : key.pollEvents()) {
                names.add(String.valueOf(event.context()));
            }
            key.reset();
            key = watcher.poll(2, TimeUnit.SECONDS);
        }
        return names;
    }
}
