package app.sayab.perf;

import java.nio.file.Files;
import java.nio.file.Path;

/** Writes the two PDF files of the P7 measurement into the folder given. */
public final class PdfFiles {

    private PdfFiles() {
    }

    public static void main(String[] args) throws Exception {
        Path folder = Files.createDirectories(Path.of(args[0]));
        // Letter scanned at 150 pixels per inch.
        Files.write(folder.resolve("escaneado.pdf"),
                PdfSamples.scanned(50_000_000, 1275, 1650));
        Files.write(folder.resolve("texto.pdf"),
                PdfSamples.text(Integer.parseInt(args[1])));
    }
}
