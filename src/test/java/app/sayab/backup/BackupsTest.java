package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.clinic.BackupLog;
import app.sayab.clinic.Patients;
import app.sayab.db.Database;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P4-03, P4-04 and P4-08. */
class BackupsTest extends BackupTestBase {

    @Test
    void p403TheSessionKeepsWorkingAndTheBackupHasTheStateOfTheDatabase() throws Exception {
        Patients patients = session.clinic().patients();

        Path backup = newest();

        // Read and write afterwards, with the search functions registered again.
        assertEquals(1, patients.search("paciente", Patients.Filter.ACTIVE, 0, 10).total());
        patients.createIncomplete("Otra Prueba", "555-000-0002");
        assertEquals(2, patients.counts().total());
        Path target = temporary.resolve("copia");
        session.close();
        Restore restore = new Restore(foldersAt(target), clock);
        try (Restore.Prepared prepared =
                restore.withPassword(backup, PASSWORD.toCharArray())) {
            prepared.commit();
        }
        session = new app.sayab.security.Access(foldersAt(target).data(), clock)
                .login(USER, PASSWORD.toCharArray());
        assertEquals(1, session.clinic().patients().counts().total());
        // A file without a row is no document: it is not backed up.
        assertFalse(Files.exists(foldersAt(target).data().resolve(DOCUMENT)));
    }

    @Test
    void p403ADatabaseOpenElsewhereStopsTheBackupAndTheSessionGoesOn() throws Exception {
        try (var keys = session.keys();
                Database second = Database.open(
                        folders.data().resolve(Database.FILE_NAME), keys.databaseKey())) {
            assertEquals(1, TestData.rows(second.connection(), "SELECT 1").size());
            assertThrows(BackupException.class, this::backUp);
        }
        assertEquals(List.of(), names(chosen));
        assertEquals(1, session.clinic().patients().counts().total());
    }

    @Test
    void p404BothDestinationsGetAVerifiedEncryptedFileAndARow() throws Exception {
        Backups.Result result = backUp();

        assertEquals(List.of(FIRST_NAME), names(chosen));
        assertEquals(List.of(FIRST_NAME), names(folders.localBackups()));
        assertArrayEquals(Files.readAllBytes(result.folderFile().orElseThrow()),
                Files.readAllBytes(result.localFile().orElseThrow()));
        assertFalse(result.folderFailed());
        assertEquals(List.of(), names(folders.tmp()));
        for (String text : List.of("Paciente Prueba", "555-000-0001", "%PDF-",
                "estudio-ficticio", "manifest.txt", "SQLite format", PASSWORD, code)) {
            assertFalse(TestData.contains(result.folderFile().orElseThrow(), text), text);
        }
        assertEquals(List.of("manual|carpeta|correcta|completado|1|6|",
                "manual|local|correcta|completado|1|6|"),
                rows("SELECT tipo, destino, verificacion, estado, cifrado, version_esquema"
                        + " FROM backups ORDER BY id"));
        assertEquals(List.of("1|"), rows("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'crear_respaldo' AND entidad = 'respaldo'"));
    }

    @Test
    void p404NeverOverwritesAndKeepsTwoLocalCopies() throws Exception {
        Path first = newest();
        byte[] bytes = Files.readAllBytes(first);
        newest();
        assertEquals(List.of("Sayab-2026-03-11-1000-2.sayabbak", FIRST_NAME), names(chosen));
        assertArrayEquals(bytes, Files.readAllBytes(first));

        clock.advance(Duration.ofMinutes(1));
        newest();
        clock.advance(Duration.ofMinutes(1));
        newest();

        assertEquals(List.of("Sayab-2026-03-11-1001.sayabbak",
                "Sayab-2026-03-11-1002.sayabbak"), names(folders.localBackups()));
    }

    @Test
    void p404IfTheFolderFailsTheLocalCopyIsStillMadeAndNoFinalNameIsLeft() throws Exception {
        // A file where the folder should be.
        Files.delete(chosen);
        Files.writeString(chosen, "x");

        Backups.Result result = backups.create(BackupLog.Kind.AUTOMATIC);

        assertTrue(result.folderFailed());
        assertTrue(result.folderFile().isEmpty());
        assertTrue(result.localFile().isPresent());
        assertEquals(List.of("automatico|carpeta|fallida|fallido|",
                "automatico|local|correcta|completado|"),
                rows("SELECT tipo, destino, verificacion, estado FROM backups ORDER BY id"));
    }

    @Test
    void p404IfNeitherDestinationWorksItFails() throws Exception {
        Files.delete(chosen);
        Files.writeString(chosen, "x");
        Files.writeString(folders.localBackups(), "x");

        assertThrows(IOException.class, this::backUp);

        assertEquals(List.of("0|"), rows("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'crear_respaldo'"));
    }

    @Test
    void p404PublishingWithAndWithoutHardLinks() throws Exception {
        Path source = Files.writeString(temporary.resolve("origen"), "nuevo");
        Path folder = Files.createDirectory(temporary.resolve("destino"));
        Publisher.Linker unsupported = (link, existing) -> {
            throw new FileSystemException("no links");
        };

        Publisher.publish(source, folder, "a");
        Publisher.publish(source, folder, "b", unsupported);

        assertEquals("nuevo", Files.readString(folder.resolve("b")));
        for (String name : List.of("a", "b")) {
            Files.writeString(folder.resolve(name), "anterior");
        }
        assertThrows(FileAlreadyExistsException.class,
                () -> Publisher.publish(source, folder, "a"));
        assertThrows(FileAlreadyExistsException.class,
                () -> Publisher.publish(source, folder, "b", unsupported));
        assertEquals("anterior", Files.readString(folder.resolve("a")));
        assertEquals("anterior", Files.readString(folder.resolve("b")));
        assertThrows(IOException.class, () -> Publisher.publish(
                temporary.resolve("no-existe"), folder, "c"));
        assertEquals(List.of("a", "b"), names(folder), "no partial file is left");
    }

    @Test
    void theBackupFolderCannotBeInsideTheData() {
        for (Path folder : List.of(folders.data().resolve("respaldos"), folders.root(),
                folders.root().getParent())) {
            assertThrows(BackupException.class, () -> backups.chooseFolder(folder));
        }
        assertEquals(chosen.toAbsolutePath().getFileName(),
                backups.folder().orElseThrow().getFileName());
    }

    @Test
    void p408OnCloseAndAtTheFirstLockOfTheDay() throws Exception {
        assertTrue(backups.dueOnClose());
        assertTrue(backups.dueOnLock());
        backUp();
        assertFalse(backups.dueOnLock());
        assertTrue(backups.dueOnClose());
        // 23:59 of the same local day, already the next one in UTC.
        clock.advance(Duration.ofHours(13).plusMinutes(59));
        assertFalse(backups.dueOnLock());
        clock.advance(Duration.ofMinutes(1));
        assertTrue(backups.dueOnLock());
    }

    @Test
    void p408OverdueAfterThreeDaysWithoutABackupInTheChosenFolder() throws Exception {
        // Never backed up: counted from the first access.
        clock.advance(Duration.ofDays(3));
        assertFalse(backups.overdue());
        clock.advance(Duration.ofDays(1));
        assertTrue(backups.overdue());

        backUp();
        assertFalse(backups.overdue());
        clock.advance(Duration.ofDays(3));
        assertFalse(backups.overdue());
        // A local copy alone does not count.
        Files.walk(chosen).sorted(java.util.Comparator.reverseOrder())
                .forEach(file -> file.toFile().delete());
        Files.writeString(chosen, "x");
        clock.advance(Duration.ofDays(1));
        backUp();
        assertTrue(backups.overdue());
        assertFalse(backups.dueOnLock());
    }
}
