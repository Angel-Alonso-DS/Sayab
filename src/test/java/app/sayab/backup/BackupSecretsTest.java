package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import app.sayab.security.OpenedKeys;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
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

/** P4-11: no password, code, key or clinical text leaves, also when things fail. */
class BackupSecretsTest extends BackupTestBase {

    private static final String SECRET = "TEXTO-CLINICO-SECRETO";
    private static final String WRONG = "frase equivocada secreta";

    private final List<String> seen = new ArrayList<>();
    private final List<String> secrets = new ArrayList<>();

    @Test
    void p411NothingSensitiveInLogsExceptionsOrMessages() throws Exception {
        session.clinic().patients().createIncomplete(SECRET, "555-000-0009");
        Files.writeString(folders.data().resolve("documents/" + SECRET + ".txt"), SECRET);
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
        assertTrue(appLog.contains("Backup not delivered"), "control");
        secrets.addAll(List.of(SECRET, PASSWORD, WRONG, code, code.replace("-", ""), "raw:",
                "555-000-0009"));
        for (String captured : List.of(appLog, records.toString(StandardCharsets.UTF_8),
                console.toString(StandardCharsets.UTF_8), String.join("\n", seen))) {
            for (String secret : secrets) {
                assertFalse(captured.contains(secret), secret);
            }
        }
    }

    private void exercise() throws Exception {
        try (OpenedKeys keys = session.keys()) {
            secrets.add(HexFormat.of().formatHex(keys.databaseKey()));
            secrets.add(HexFormat.of().formatHex(keys.backupFileKey(new byte[32])));
            seen.add(keys.toString());
        }
        Path backup = newest();
        Restore restore = new Restore(foldersAt(temporary.resolve("destino")), clock);
        fails(() -> restore.withPassword(backup, WRONG.toCharArray()));
        fails(() -> restore.withRecoveryCode(backup, "no es un codigo".toCharArray()));
        fails(() -> restore.withPassword(temporary.resolve(SECRET), WRONG.toCharArray()));
        fails(() -> backups.chooseFolder(folders.data()));
        try (Restore.Prepared prepared =
                restore.withPassword(backup, PASSWORD.toCharArray())) {
            seen.add(prepared.toString());
        }
        byte[] bytes = Files.readAllBytes(backup);
        bytes[bytes.length - 1] ^= 1;
        Files.write(backup, bytes);
        fails(() -> restore.withPassword(backup, PASSWORD.toCharArray()));
        Files.delete(chosen.resolve(backup.getFileName()));
        Files.delete(chosen);
        Files.writeString(chosen, "x");
        seen.add(backUp().toString().replace(temporary.toString(), ""));
        Files.walk(folders.localBackups()).sorted(java.util.Comparator.reverseOrder())
                .forEach(path -> path.toFile().delete());
        Files.writeString(folders.localBackups(), "x");
        fails(this::backUp);
    }

    private void fails(org.junit.jupiter.api.function.Executable operation) {
        IOException error = assertThrows(IOException.class, operation);
        seen.add(error.getMessage());
        seen.add(error.toString());
        assertNull(error.getCause());
        error.printStackTrace();
    }
}
