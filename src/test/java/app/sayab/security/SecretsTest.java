package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import app.sayab.TestData;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;

/** P3-12: no password, code or key leaves. */
class SecretsTest extends AccessTestBase {

    private static final String WRONG = "frase equivocada secreta";
    private static final String WEAK = "debil-739";

    private final List<String> seen = new ArrayList<>();
    private final List<String> secrets = new ArrayList<>();

    @Test
    void p312NoSecretInLogsExceptionsMessagesOrToString() throws Exception {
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
        Handler file = AppLog.install(directory.resolve("logs"));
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

        String appLog = Files.readString(directory.resolve("logs").resolve(AppLog.FILE_NAME));
        // Control: the captures did receive the application's records.
        assertTrue(appLog.contains("Access operation failed"));
        assertTrue(records.toString(StandardCharsets.UTF_8).contains("Database opened"));
        secrets.addAll(List.of(PASSWORD, NEW_PASSWORD, WRONG, WEAK, "raw:"));
        for (String captured : List.of(appLog, records.toString(StandardCharsets.UTF_8),
                console.toString(StandardCharsets.UTF_8), String.join("\n", seen))) {
            for (String secret : secrets) {
                assertFalse(captured.contains(secret), secret);
            }
        }
    }

    private void exercise() throws Exception {
        secret(code);
        fails(() -> access.prepareFirstStart(DOCTOR, USER, PASSWORD.toCharArray()));
        fails(() -> login(WRONG));
        fails(() -> access.login("otra", PASSWORD.toCharArray()));
        String wrongCode = new String(RecoveryCode.generate());
        secret(wrongCode);
        fails(() -> access.recover(wrongCode.toCharArray(), NEW_PASSWORD.toCharArray()));
        fails(() -> access.recover(code.toCharArray(), WEAK.toCharArray()));
        try (Session session = login(PASSWORD)) {
            seen.add(access.toString());
            seen.add(session.toString());
            key(session.databaseKey());
            key(session.documentKey());
            key(session.backupKey());
            fails(() -> session.changePassword(
                    PASSWORD.toCharArray(), WEAK.toCharArray()));
            fails(() -> session.verifyPassword(WRONG.toCharArray()));
            fails(() -> session.prepareRecoveryCode(WRONG.toCharArray()));
            Session.NewCode pending = session.prepareRecoveryCode(PASSWORD.toCharArray());
            seen.add(pending.toString());
            secret(new String(pending.recoveryCode()));
            var obstacle = Files.createDirectory(directory.resolve("sayab.keys.tmp"));
            fails(pending::commit);
            Files.delete(obstacle);
            pending.commit();
            session.changePassword(PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray());
        }
        for (int i = 0; i < 5; i++) {
            fails(() -> login(WRONG));
        }
        fails(() -> login(NEW_PASSWORD));
        clock.advance(Duration.ofHours(1));
        Files.writeString(main(), "dañado");
        Files.writeString(copy(), "dañado");
        fails(() -> login(NEW_PASSWORD));
        assertNull(RecoveryCode.normalize(WRONG.toCharArray()));
        assertFalse(TestData.contains(directory.resolve("logs").resolve(AppLog.FILE_NAME),
                NEW_PASSWORD));
    }

    private void secret(String recoveryCode) {
        secrets.add(recoveryCode);
        secrets.add(recoveryCode.replace("-", ""));
    }

    private void key(byte[] key) {
        secrets.add(HexFormat.of().formatHex(key));
        secrets.add(HexFormat.of().withUpperCase().formatHex(key));
    }

    private void fails(Runnable operation) {
        try {
            operation.run();
        } catch (AccessException e) {
            seen.add(e.getMessage());
            seen.add(e.toString());
            assertNull(e.getCause());
            e.printStackTrace();
            return;
        }
        throw new AssertionError("The operation did not fail");
    }
}
