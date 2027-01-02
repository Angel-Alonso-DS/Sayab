package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.perf.PdfSamples;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfDocumentTest {

    @TempDir
    Path root;

    /** Opening and drawing writes no file, not even one that is removed at once. */
    @Test
    void nothingIsWrittenWhileAPdfIsShown() throws Exception {
        Path temporary = Files.createDirectory(root.resolve("tmp"));
        Path home = Files.createDirectory(root.resolve("home"));
        // A font of the user, as every Windows computer has fonts: PDFBox scans them to stand
        // in for a font that a PDF does not carry, and writes a list of them in the home.
        Path font = Files.createDirectory(home.resolve(".fonts")).resolve("prueba.ttf");
        try (InputStream in = getClass().getResourceAsStream("/fonts/Baloo2-Regular.ttf")) {
            Files.copy(in, font);
        }
        // A JPEG inside, which goes through ImageIO, and a font that is not embedded.
        Path scanned = Files.write(root.resolve("escaneado.pdf"),
                PdfSamples.scanned(200_000, 400, 520));
        Path text = Files.write(root.resolve("texto.pdf"), PdfSamples.text(2));
        Path output = root.resolve("salida.txt");

        Process process = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "--enable-native-access=ALL-UNNAMED",
                "-Dglass.platform=Headless", "-Dprism.order=sw", "-Djava.awt.headless=true",
                "-Djavafx.cachedir=" + root.resolve("javafx"),
                "-Djava.io.tmpdir=" + temporary, "-Duser.home=" + home,
                "-cp", System.getProperty("sayab.test.classpath"), PdfDiskProbe.class.getName(),
                scanned.toString(), text.toString())
                .redirectErrorStream(true).redirectOutput(output.toFile()).start();

        assertTrue(process.waitFor(5, TimeUnit.MINUTES));
        List<String> lines = Files.readAllLines(output, StandardCharsets.UTF_8);
        assertEquals(0, process.exitValue(), lines.toString());
        assertTrue(lines.contains("rendered 2"), lines.toString());
        assertTrue(lines.contains("control true"), lines.toString());
        assertEquals(List.of(), lines.stream().filter(line -> line.startsWith("created "))
                .toList(), lines.toString());
        assertEquals(List.of(), files(temporary));
        assertEquals(List.of(font.getParent(), font), files(home));
    }

    private static List<Path> files(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> !file.equals(folder)).toList();
        }
    }
}
