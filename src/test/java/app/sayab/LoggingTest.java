package app.sayab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.backup.BackupService;
import app.sayab.db.Database;
import app.sayab.security.TestKeys;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LoggingTest {

    private static final Logger LOG = Logger.getLogger(LoggingTest.class.getName());

    private final StringBuilder errorMessages = new StringBuilder();
    private int failures;
    private byte[] key;

    @TempDir
    Path directory;

    @Test
    void p005NoClinicalTextOrPasswordInLogsErrorsOrMessages() throws Exception {
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        Logger root = Logger.getLogger("");
        Level level = root.getLevel();
        PrintStream out = System.out;
        PrintStream err = System.err;
        // Everything java.util.logging emits, including library records at any level.
        StreamHandler capture = new StreamHandler(records, new SimpleFormatter());
        capture.setLevel(Level.ALL);
        root.setLevel(Level.ALL);
        root.addHandler(capture);
        Handler file = AppLog.install(directory.resolve("logs"));
        try (PrintStream stream = new PrintStream(console, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            System.setErr(stream);
            exerciseApplication();
        } finally {
            System.setOut(out);
            System.setErr(err);
            AppLog.uninstall(file);
            root.removeHandler(capture);
            root.setLevel(level);
            capture.close();
        }

        String appLog = Files.readString(directory.resolve("logs").resolve(AppLog.FILE_NAME));
        assertEquals(7, failures);
        // Controls: the captures did receive the application's records.
        assertTrue(appLog.contains("Backup restored"));
        assertTrue(appLog.contains("Operation failed"));
        assertTrue(records.toString(StandardCharsets.UTF_8).contains("Backup restored"));

        List<String> forbidden = List.of(new String(TestData.password()), "Clave-de-prueba",
                "clave-equivocada", TestData.REASON_TEXT, TestData.DIAGNOSIS_TEXT,
                "TEXTO-NUEVO-CLINICO", "Prueba 01", "555-000-0001");
        for (String captured : List.of(appLog, records.toString(StandardCharsets.UTF_8),
                console.toString(StandardCharsets.UTF_8), errorMessages.toString())) {
            assertFalse(captured.contains(HexFormat.of().formatHex(key)), "database key");
            for (String text : forbidden) {
                assertFalse(captured.contains(text), text);
            }
        }
    }

    /** Successful operations and the failures that could echo sensitive values. */
    private void exerciseApplication() throws Exception {
        Path data = Files.createDirectory(directory.resolve("data"));
        Path databaseFile = data.resolve(Database.FILE_NAME);
        Path backup = directory.resolve("copia.sayabbak");
        char[] wrong = "clave-equivocada".toCharArray();
        key = TestKeys.install(data, TestData.password());
        byte[] wrongKey = key.clone();
        wrongKey[0] ^= 1;

        try (Database database = TestData.seeded(data, key);
                Statement statement = database.connection().createStatement()) {
            fails(() -> statement.executeUpdate(
                    "UPDATE notas SET diagnostico = 'TEXTO-NUEVO-CLINICO' WHERE id = 1"));
            // A trigger, a CHECK and a foreign key, each with sensitive values in the row.
            fails(() -> statement.executeUpdate(
                    "INSERT INTO pacientes (id, nombre, apellido_paterno, telefono)"
                            + " VALUES (1, 'Paciente', 'Prueba 01', '555-000-0001')"));
            fails(() -> statement.executeUpdate(
                    "INSERT INTO pacientes (nombre, telefono, estado)"
                            + " VALUES ('Prueba 01', '555-000-0001', 'activo')"));
            fails(() -> statement.executeUpdate(
                    "INSERT INTO notas (paciente_id, tipo, diagnostico)"
                            + " VALUES (999, 'subsecuente', 'TEXTO-NUEVO-CLINICO')"));
        }
        fails(() -> Database.open(databaseFile, wrongKey));
        BackupService.create(data, backup, TestData.password());
        fails(() -> BackupService.verify(backup, wrong));
        fails(() -> BackupService.restore(backup, data, TestData.password()));
        BackupService.restore(backup, directory.resolve("restored"), TestData.password());
    }

    private void fails(Action action) {
        try {
            action.run();
        } catch (Exception e) {
            failures++;
            AppLog.failure(LOG, "Operation failed", e);
            e.printStackTrace();
            for (Throwable cause = e; cause != null; cause = cause.getCause()) {
                errorMessages.append(cause.getMessage()).append('\n');
            }
        }
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }
}
