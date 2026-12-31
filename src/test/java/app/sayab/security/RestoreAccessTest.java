package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.backup.BackupService;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** A backup carries the key file, so that it can be used in a new folder (D-032). */
class RestoreAccessTest extends AccessTestBase {

    private Path restored() throws Exception {
        try (Session session = login(PASSWORD)) {
            session.clinic().patients().createIncomplete("Paciente Prueba", "555-000-0001");
        }
        Path backup = directory.resolveSibling(directory.getFileName() + ".sayabbak");
        Path target = directory.resolveSibling(directory.getFileName() + "-restored");
        BackupService.create(directory, backup, PASSWORD.toCharArray());
        BackupService.restore(backup, target, PASSWORD.toCharArray());
        Files.delete(backup);
        assertTrue(Files.exists(target.resolve(KeyFile.NAME)));
        return target;
    }

    private static void delete(Path folder) throws Exception {
        try (var paths = Files.walk(folder)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    @Test
    void restoredBackupOpensWithThePassword() throws Exception {
        Path target = restored();
        try (Session session = new Access(target, clock)
                .login(USER, PASSWORD.toCharArray())) {
            assertEquals(1, session.clinic().patients().counts().total());
        } finally {
            delete(target);
        }
    }

    @Test
    void restoredBackupOpensWithTheRecoveryCode() throws Exception {
        Path target = restored();
        try (Session session = new Access(target, clock)
                .recover(code.toCharArray(), NEW_PASSWORD.toCharArray())) {
            assertEquals(1, session.clinic().patients().counts().total());
        } finally {
            delete(target);
        }
    }
}
