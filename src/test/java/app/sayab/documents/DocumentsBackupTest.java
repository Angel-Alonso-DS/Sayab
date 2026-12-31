package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.backup.BackupException;
import app.sayab.backup.Backups;
import app.sayab.backup.Restore;
import app.sayab.clinic.BackupLog;
import app.sayab.security.Access;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P5-07 and P5-08, and what happens when the file of a document is missing (D-036). */
class DocumentsBackupTest extends DocumentsTestBase {

    private Path chosenFolder;
    private Backups backups;

    @BeforeEach
    void chooseFolder() throws Exception {
        chosenFolder = temporary.resolve("Sayab Respaldos");
        backups = new Backups(session, folders, clock);
        backups.chooseFolder(chosenFolder);
    }

    private Path backUp() throws BackupException {
        return backups.create(BackupLog.Kind.MANUAL).folderFile().orElseThrow();
    }

    @Test
    void p508RestoredElsewhereTheDocumentsAreRead() throws Exception {
        byte[] content = pdf(2_500_000);
        long id = documents.attach(chosen(ORIGINAL, content), patient);
        long withdrawn = documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        documents.withdraw(withdrawn, "Adjuntado por error");

        Path backup = backUp();
        assertNothingInClear(folders.root());
        session.close();

        var target = foldersAt(temporary.resolve("otra"));
        try (Restore.Prepared prepared = new Restore(target, clock)
                .withPassword(backup, PASSWORD.toCharArray())) {
            // What waits for confirmation in tmp is as encrypted as the data.
            assertEquals(3, files(target.tmp()).stream()
                    .filter(file -> !file.getFileName().toString().startsWith("sayab.keys"))
                    .filter(file -> !file.getFileName().toString().startsWith("manifest"))
                    .count());
            assertNothingInClear(target.root());
            prepared.commit();
        }
        session = new Access(target.data(), clock).login(USER, PASSWORD.toCharArray());
        documents = Documents.open(session, target);

        assertArrayEquals(content, documents.read(id).bytes());
        assertEquals(100, documents.read(withdrawn).bytes().length);
        assertEquals(List.of(), files(target.quarantine()));
        assertNothingInClear(target.root());
    }

    private static List<String> names(Path folder) throws IOException {
        return files(folder).stream().map(file -> file.getFileName().toString()).toList();
    }

    private List<String> deletions() throws Exception {
        return sql("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'eliminar_respaldo'");
    }

    private List<String> lastRows() throws Exception {
        return sql("SELECT destino, verificacion, estado FROM"
                + " (SELECT * FROM backups ORDER BY id DESC LIMIT 2) ORDER BY id");
    }

    private void nextDay() {
        clock.advance(Duration.ofDays(1));
    }

    @Test
    void d036WhileAFileIsMissingBackupsAreIncompleteAndNothingIsRemoved() throws Exception {
        long first = documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        long second = documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        documents.withdraw(second, "Adjuntado por error");
        for (int i = 0; i < 9; i++) {
            backUp();
            nextDay();
        }
        assertEquals(7, files(chosenFolder).size());
        assertEquals(2, files(folders.localBackups()).size());
        assertEquals(0, backups.missingOrDamagedDocuments());

        // One of them withdrawn: its file counts too.
        Path one = stored(first);
        Path other = stored(second);
        byte[] oneBytes = Files.readAllBytes(one);
        byte[] otherBytes = Files.readAllBytes(other);
        Files.delete(one);
        Files.delete(other);
        assertEquals(2, backups.missingOrDamagedDocuments());
        List<String> folder = names(chosenFolder);
        List<String> local = names(folders.localBackups());
        List<String> deletions = deletions();

        // Days without any backup, so that the incomplete ones are what ends the delay.
        clock.advance(Duration.ofDays(5));
        assertTrue(backups.overdue());
        assertTrue(backups.dueOnLock());
        Path incomplete = backUp();
        assertFalse(backups.overdue());
        assertFalse(backups.dueOnLock());
        assertEquals(List.of("carpeta|incompleta|completado|", "local|incompleta|completado|"),
                lastRows());
        nextDay();
        backUp();

        assertEquals(folder.size() + 2, files(chosenFolder).size());
        assertTrue(names(chosenFolder).containsAll(folder));
        assertEquals(local.size() + 2, files(folders.localBackups()).size());
        assertTrue(names(folders.localBackups()).containsAll(local));
        assertEquals(deletions, deletions());

        // It can be restored, and tells the same there.
        var target = foldersAt(temporary.resolve("otra"));
        try (Restore.Prepared prepared = new Restore(target, clock)
                .withPassword(incomplete, PASSWORD.toCharArray())) {
            prepared.commit();
        }
        try (var restored = new Access(target.data(), clock)
                .login(USER, PASSWORD.toCharArray())) {
            assertEquals(2, new Backups(restored, target, clock).missingOrDamagedDocuments());
        }

        Files.write(one, oneBytes);
        Files.write(other, otherBytes);
        nextDay();
        backUp();

        assertEquals(0, backups.missingOrDamagedDocuments());
        assertEquals(List.of("carpeta|correcta|completado|", "local|correcta|completado|"),
                lastRows());
        assertEquals(7, files(chosenFolder).size());
        assertEquals(2, files(folders.localBackups()).size());
    }

    @Test
    void d037ADamagedDocumentCountsAsMissing() throws Exception {
        long id = documents.attach(chosen(ORIGINAL, pdf(2_500_000)), patient);
        for (int i = 0; i < 9; i++) {
            backUp();
            nextDay();
        }
        Path file = stored(id);
        byte[] good = Files.readAllBytes(file);
        byte[] altered = good.clone();
        altered[altered.length / 2] ^= 1;
        Files.write(file, altered);
        assertEquals(1, backups.missingOrDamagedDocuments());
        List<String> folder = names(chosenFolder);
        List<String> local = names(folders.localBackups());
        List<String> deletions = deletions();

        backUp();

        assertEquals(List.of("carpeta|incompleta|completado|", "local|incompleta|completado|"),
                lastRows());
        assertTrue(names(chosenFolder).containsAll(folder));
        assertEquals(folder.size() + 1, files(chosenFolder).size());
        assertTrue(names(folders.localBackups()).containsAll(local));
        assertEquals(deletions, deletions());

        Files.write(file, good);
        nextDay();
        backUp();

        assertEquals(0, backups.missingOrDamagedDocuments());
        assertEquals(List.of("carpeta|correcta|completado|", "local|correcta|completado|"),
                lastRows());
        assertEquals(7, files(chosenFolder).size());
        assertEquals(2, files(folders.localBackups()).size());
    }

    @Test
    void d037AnAuthenticFileWithAnotherHashCountsToo() throws Exception {
        documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        assertEquals(0, backups.missingOrDamagedDocuments());
        // Only possible by removing the trigger first.
        sql("DROP TRIGGER trg_documentos_update");
        sql("UPDATE documentos SET hash_integridad = '" + "0".repeat(64) + "'");

        assertEquals(1, backups.missingOrDamagedDocuments());
    }

    /** The time is for the report of the milestone: nothing is asserted about it. */
    @Test
    void d037TimeToCheck200Megabytes() throws Exception {
        for (int i = 0; i < 4; i++) {
            documents.attach(chosen(ORIGINAL, pdf(Documents.MAX_SIZE)), patient);
        }
        long start = System.nanoTime();
        assertEquals(0, backups.missingOrDamagedDocuments());
        long checked = System.nanoTime();
        backUp();
        long end = System.nanoTime();

        System.out.println("check-ms " + (checked - start) / 1_000_000
                + " backup-ms " + (end - checked) / 1_000_000);
    }

    @Test
    void anUnfinishedFileIsLeftOutOfTheBackup() throws Exception {
        documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        Files.writeString(folders.data().resolve("documents/" + "2".repeat(32)
                + ".sayabdoc.part"), "a medias");
        Path backup = backUp();
        session.close();

        var target = foldersAt(temporary.resolve("otra"));
        try (Restore.Prepared prepared = new Restore(target, clock)
                .withPassword(backup, PASSWORD.toCharArray())) {
            prepared.commit();
        }
        assertEquals(1, files(target.data().resolve("documents")).size());
    }
}
