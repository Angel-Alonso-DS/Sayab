package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import app.sayab.backup.Backups;
import app.sayab.clinic.BackupLog;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** P5-09: no original name, content, key or clinical text leaves, also when things fail. */
class DocumentsSecretsTest extends DocumentsTestBase {

    private static final String REASON = "MOTIVO-CLINICO-SECRETO";

    private final List<String> seen = new ArrayList<>();
    private final List<String> secrets = new ArrayList<>(List.of(MARKER, ORIGINAL,
            "estudio-de-paciente", REASON, PASSWORD, "Paciente Prueba"));

    @Test
    void p509NothingSensitiveInLogsExceptionsOrMessages() throws Exception {
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        Logger root = Logger.getLogger("");
        Level level = root.getLevel();
        PrintStream out = System.out;
        PrintStream err = System.err;
        StreamHandler capture = new StreamHandler(records, new SimpleFormatter());
        capture.setLevel(Level.ALL);
        root.setLevel(Level.ALL);
        root.addHandler(capture);
        Handler file = AppLog.install(folders.logs());
        try (PrintStream stream = new PrintStream(console, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            System.setErr(stream);
            exercise();
        } finally {
            System.setOut(out);
            System.setErr(err);
            AppLog.uninstall(file);
            root.removeHandler(capture);
            root.setLevel(level);
            capture.close();
        }

        String appLog = Files.readString(folders.logs().resolve(AppLog.FILE_NAME));
        assertTrue(appLog.contains("moved to quarantine: 1"), "control");
        assertTrue(appLog.contains("Chosen file not readable"), "control");
        assertTrue(appLog.contains("Documents missing from the backup: 1"), "control");
        for (String captured : List.of(appLog, records.toString(StandardCharsets.UTF_8),
                console.toString(StandardCharsets.UTF_8), String.join("\n", seen))) {
            for (String secret : secrets) {
                assertFalse(captured.contains(secret), secret);
            }
        }
    }

    private void exercise() throws Exception {
        byte[] documentKey = session.documentKey();
        secrets.add(HexFormat.of().formatHex(documentKey));
        Path source = chosen(ORIGINAL, pdf(100));
        long id = documents.attach(source, patient);
        seen.add(documents.read(id).toString());
        seen.add(documents.list(patient, true).toString());
        fails(() -> documents.attach(source.resolveSibling("no-existe-" + ORIGINAL), patient));
        fails(() -> documents.attach(chosen(ORIGINAL + ".txt",
                MARKER.getBytes(StandardCharsets.UTF_8)), patient));
        fails(() -> documents.attach(source, 99));
        fails(() -> documents.attachToNote(source, patient, 99));
        documents.withdraw(id, REASON);
        seen.add(documents.list(patient, true).toString());
        fails(() -> documents.withdraw(id, REASON));
        byte[] bytes = Files.readAllBytes(stored(id));
        bytes[bytes.length - 1] ^= 1;
        Files.write(stored(id), bytes);
        fails(() -> documents.read(id));
        Files.delete(stored(id));
        fails(() -> documents.read(id));
        new Backups(session, folders, clock).create(BackupLog.Kind.MANUAL);
        Files.copy(source, stored(id).resolveSibling(ORIGINAL));
        documents.quarantineOrphans();
    }

    private void fails(Executable operation) {
        Exception error = assertThrows(Exception.class, operation);
        seen.add(String.valueOf(error.getMessage()));
        seen.add(error.toString());
        assertNull(error.getCause());
        error.printStackTrace();
    }
}
