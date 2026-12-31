package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.documents.Documents;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** P4-09: a backup far larger than the heap is created, verified and restored. */
class MemoryTest extends BackupTestBase {

    private static final int MEGABYTES = 200;

    @Test
    void p409TheBackupIsNeverHeldWholeInMemory() throws Exception {
        // A document of the largest size, more than the heap: the check of D-037 streams it.
        byte[] document = new byte[Documents.MAX_SIZE];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, document, 0, 5);
        // Attached first: opening the documents sets aside any file without a row.
        Documents.open(session, folders)
                .attach(Files.write(temporary.resolve("grande.pdf"), document), 1);
        try (OutputStream out =
                Files.newOutputStream(folders.data().resolve("documents/grande.bin"))) {
            byte[] block = random(1 << 20);
            for (int i = 0; i < MEGABYTES; i++) {
                out.write(block);
            }
        }
        session.close();
        Path target = temporary.resolve("restaurado");
        Path output = temporary.resolve("salida.txt");

        Process process = new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx48m", "--enable-native-access=ALL-UNNAMED",
                "-Dorg.sqlite.tmpdir=" + System.getProperty("org.sqlite.tmpdir"),
                "-cp", System.getProperty("sayab.test.classpath"), MemoryProbe.class.getName(),
                folders.root().toString(), target.toString(), chosen.toString(), USER, PASSWORD)
                .redirectErrorStream(true).redirectOutput(output.toFile()).start();

        assertTrue(process.waitFor(5, TimeUnit.MINUTES));
        List<String> lines = Files.readAllLines(output, StandardCharsets.UTF_8);
        assertEquals(0, process.exitValue(), lines.toString());
        assertTrue(lines.contains("whole file does not fit"), lines.toString());
        assertTrue(lines.contains("damaged 0"), lines.toString());
        assertEquals(MEGABYTES * (1L << 20),
                Files.size(foldersAt(target).data().resolve("documents/grande.bin")));
    }
}
