package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.sayab.backup.BackupException;
import app.sayab.backup.Backups;
import app.sayab.backup.Restore;
import app.sayab.clinic.BackupLog;
import app.sayab.security.Access;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P5-07 and P5-08, and that a backup holds the file of every document (D-035). */
class DocumentsBackupTest extends DocumentsTestBase {

    private Path chosenFolder;
    private Backups backups;

    @BeforeEach
    void chooseFolder() throws Exception {
        chosenFolder = temporary.resolve("Sayab Respaldos");
        backups = new Backups(session, folders, CLOCK);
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
        try (Restore.Prepared prepared = new Restore(target, CLOCK)
                .withPassword(backup, PASSWORD.toCharArray())) {
            // What waits for confirmation in tmp is as encrypted as the data.
            assertEquals(3, files(target.tmp()).stream()
                    .filter(file -> !file.getFileName().toString().startsWith("sayab.keys"))
                    .filter(file -> !file.getFileName().toString().startsWith("manifest"))
                    .count());
            assertNothingInClear(target.root());
            prepared.commit();
        }
        session = new Access(target.data(), CLOCK).login(USER, PASSWORD.toCharArray());
        documents = Documents.open(session, target);

        assertArrayEquals(content, documents.read(id).bytes());
        assertEquals(100, documents.read(withdrawn).bytes().length);
        assertEquals(List.of(), files(target.quarantine()));
        assertNothingInClear(target.root());
    }

    @Test
    void aBackupThatLacksTheFileOfADocumentIsNotMade() throws Exception {
        long id = documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        long withdrawn = documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        documents.withdraw(withdrawn, "Adjuntado por error");
        for (long missing : new long[] {id, withdrawn}) {
            Path file = stored(missing);
            byte[] bytes = Files.readAllBytes(file);
            Files.delete(file);

            BackupException error = assertThrows(BackupException.class, this::backUp);

            assertEquals("Al respaldo le falta un documento.", error.getMessage());
            assertEquals(List.of(), files(chosenFolder));
            assertEquals(List.of(), files(folders.localBackups()));
            Files.write(file, bytes);
        }
        backUp();
    }

    @Test
    void anUnfinishedFileIsLeftOutOfTheBackup() throws Exception {
        documents.attach(chosen(ORIGINAL, pdf(100)), patient);
        Files.writeString(folders.data().resolve("documents/" + "2".repeat(32)
                + ".sayabdoc.part"), "a medias");
        Path backup = backUp();
        session.close();

        var target = foldersAt(temporary.resolve("otra"));
        try (Restore.Prepared prepared = new Restore(target, CLOCK)
                .withPassword(backup, PASSWORD.toCharArray())) {
            prepared.commit();
        }
        assertEquals(1, files(target.data().resolve("documents")).size());
    }
}
