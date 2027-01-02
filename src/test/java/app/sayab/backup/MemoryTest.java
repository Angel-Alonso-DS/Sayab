package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.db.Database;
import app.sayab.documents.Documents;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** P4-09: a backup and documents far larger than the heap go through it in pieces. */
class MemoryTest extends BackupTestBase {

    private static final int MEGABYTES = 100;
    private static final int DOCUMENTS = 4;

    @Test
    void p409TheBackupIsNeverHeldWholeInMemory() throws Exception {
        // A document of the largest size, more than the heap: the check of D-037 streams it.
        byte[] document = new byte[Documents.MAX_SIZE];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, document, 0, 5);
        Documents documents = Documents.open(session, folders);
        Path chosenFile = Files.write(temporary.resolve("grande.pdf"), document);
        for (int i = 0; i < DOCUMENTS; i++) {
            documents.attach(chosenFile, 1);
        }
        // And a database, which is what a backup holds, larger than the heap too.
        try (var keys = session.keys();
                var database = Database.open(folders.data().resolve(Database.FILE_NAME),
                        keys.databaseKey());
                var statement = database.connection().createStatement()) {
            statement.execute("CREATE TABLE relleno (x BLOB)");
            for (int i = 0; i < MEGABYTES / 10; i++) {
                statement.execute("INSERT INTO relleno VALUES (randomblob(10485760))");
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
        try (Stream<Path> restored =
                Files.list(foldersAt(target).data().resolve("documents"))) {
            assertEquals(DOCUMENTS, restored.count());
        }
    }
}
