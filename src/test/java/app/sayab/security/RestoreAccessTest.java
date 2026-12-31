package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.backup.BackupException;
import app.sayab.backup.Backups;
import app.sayab.backup.DataFolders;
import app.sayab.backup.Restore;
import app.sayab.clinic.BackupLog;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P4-05 (and D-032): a backup restored into a new folder, then entered. */
class RestoreAccessTest extends AccessTestBase {

    @TempDir
    Path elsewhere;

    private DataFolders folders(Path root) {
        return DataFolders.resolve(Map.of("SAYAB_HOME", root.toString()), "Linux", root);
    }

    private Path backup() throws Exception {
        try (Session session = login(PASSWORD)) {
            session.clinic().patients().createIncomplete("Paciente Prueba", "555-000-0001");
            // The installation of this base class keeps its data directly in the directory.
            Backups backups = new Backups(session, folders(elsewhere.resolve("origen")), clock);
            return backups.create(BackupLog.Kind.MANUAL).localFile().orElseThrow();
        }
    }

    private Restore restore() {
        return new Restore(folders(elsewhere.resolve("nueva")), clock);
    }

    private Path restoredData() {
        return folders(elsewhere.resolve("nueva")).data();
    }

    @Test
    void p405RestoredIntoANewFolderItOpensWithThePassword() throws Exception {
        Path backup = backup();
        try (Restore.Prepared prepared =
                restore().withPassword(backup, PASSWORD.toCharArray())) {
            assertTrue(prepared.currentDataDate().isEmpty());
            assertTrue(prepared.commit().isEmpty());
        }
        assertTrue(Files.exists(restoredData().resolve(KeyFile.COPY_NAME)));
        try (Session session = new Access(restoredData(), clock)
                .login(USER, PASSWORD.toCharArray())) {
            assertEquals(1, session.clinic().patients().counts().total());
        }
    }

    @Test
    void p405RestoredWithTheRecoveryCodeANewPasswordIsSet() throws Exception {
        Path backup = backup();
        String typed = code.toLowerCase().replace("-", " ");
        try (Restore.Prepared prepared =
                restore().withRecoveryCode(backup, typed.toCharArray())) {
            prepared.commit();
        }
        try (Session session = new Access(restoredData(), clock)
                .recover(code.toCharArray(), NEW_PASSWORD.toCharArray())) {
            assertEquals(1, session.clinic().patients().counts().total());
        }
    }

    @Test
    void p405ALaterPasswordDoesNotOpenAnEarlierBackup() throws Exception {
        Path backup = backup();
        try (Session session = login(PASSWORD)) {
            session.changePassword(PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray());
        }
        assertThrows(BackupException.class,
                () -> restore().withPassword(backup, NEW_PASSWORD.toCharArray()));
        restore().withPassword(backup, PASSWORD.toCharArray()).close();
        restore().withRecoveryCode(backup, code.toCharArray()).close();
    }
}
