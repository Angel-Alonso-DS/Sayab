package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.db.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** P4-06 and the interrupted restoration (D-034). P4-05 is in RestoreAccessTest. */
class RestoreTest extends BackupTestBase {

    private static final String PREVIOUS = "datos-anteriores-2026-03-12-1000";

    private Path backup;
    private Map<String, Integer> current;

    /** A backup with one patient; afterwards there are two, a day later. */
    private Restore.Prepared prepare() throws Exception {
        backup = newest();
        clock.advance(Duration.ofDays(1));
        session.clinic().patients().createIncomplete("Otra Prueba", "555-000-0002");
        session.close();
        current = contents(folders.data());
        return new Restore(folders, clock).withPassword(backup, PASSWORD.toCharArray());
    }

    private int patients() {
        session = access.login(USER, PASSWORD.toCharArray());
        return session.clinic().patients().counts().total();
    }

    @Test
    void p406TheCurrentDataAreMovedAsideIntact() throws Exception {
        try (Restore.Prepared prepared = prepare()) {
            assertEquals(clock.instant().minus(Duration.ofDays(1)), prepared.backupDate());
            assertTrue(prepared.currentDataDate().isPresent());
            // Nothing changes until it is confirmed.
            assertEquals(current, contents(folders.data()));

            Path previous = prepared.commit().orElseThrow();

            assertEquals(folders.root().resolve(PREVIOUS), previous);
            assertEquals(current, contents(previous));
        }
        assertEquals(List.of(), names(folders.tmp()));
        assertEquals(1, patients());
        assertEquals(List.of("1|"), rows("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'restaurar_respaldo' AND entidad = 'respaldo'"));
    }

    @Test
    void p406ClosingWithoutConfirmingChangesNothing() throws Exception {
        prepare().close();
        assertEquals(current, contents(folders.data()));
        assertEquals(List.of(), names(folders.tmp()));
        assertFalse(Files.exists(folders.root().resolve(PREVIOUS)));
    }

    private static final class PowerCut extends Error {
        private static final long serialVersionUID = 1L;
    }

    private void interrupt() throws Exception {
        Restore.Prepared prepared = prepare();
        prepared.betweenMoves = () -> {
            throw new PowerCut();
        };
        assertThrows(PowerCut.class, prepared::commit);
        assertFalse(Files.exists(folders.data()));
        assertTrue(Files.exists(folders.tmp().resolve(Restore.MARKER)));
    }

    @Test
    void interruptedBetweenTheMovesItIsFinished() throws Exception {
        interrupt();

        new Restore(folders, clock).recoverInterrupted();

        assertEquals(current, contents(folders.root().resolve(PREVIOUS)));
        assertEquals(List.of(), names(folders.tmp()));
        assertEquals(1, patients());
    }

    @Test
    void interruptedAndWithoutThePreparedFilesItIsUndone() throws Exception {
        interrupt();
        for (String name : names(folders.tmp())) {
            if (name.startsWith("restauracion-")) {
                Archive.deleteRecursively(folders.tmp().resolve(name));
            }
        }

        new Restore(folders, clock).recoverInterrupted();

        assertEquals(current, contents(folders.data()));
        assertFalse(Files.exists(folders.root().resolve(PREVIOUS)));
        assertEquals(List.of(), names(folders.tmp()));
        assertEquals(2, patients());
    }

    @Test
    void anAbandonedPreparationIsRemovedAtStartUp() throws Exception {
        prepare();
        assertFalse(names(folders.tmp()).isEmpty());

        new Restore(folders, clock).recoverInterrupted();

        assertEquals(List.of(), names(folders.tmp()));
        assertEquals(current, contents(folders.data()));
    }

    @Test
    void theNewestBackupOfAFolderIsProposedFirst() throws Exception {
        backUp();
        clock.advance(Duration.ofDays(1));
        Path second = newest();
        Files.writeString(chosen.resolve("otro.sayabbak"), "no es un respaldo");

        List<Restore.Available> available = Restore.available(chosen);

        assertEquals(2, available.size());
        assertEquals(second.getFileName(), available.getFirst().file().getFileName());
        assertTrue(Files.exists(folders.data().resolve(Database.FILE_NAME)));
    }
}
