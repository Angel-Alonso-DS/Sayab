package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import app.sayab.clinic.Patients;
import app.sayab.documents.Documents;
import app.sayab.documents.IntegrityCheck;
import app.sayab.security.Access;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Documents are copied once, beside the backups (D-054, design §4.1, §6 and §7). */
class DocumentCopiesTest extends BackupTestBase {

    private Documents documents;
    private long patient;
    private Path copies;
    /** What was written to the chosen folder or the local one, in order. */
    private final List<String> written = new ArrayList<>();

    @BeforeEach
    void open() throws Exception {
        // The base class leaves a file without a row, which is not a document.
        Files.delete(folders.data().resolve(DOCUMENT));
        documents = Documents.open(session, folders);
        patient = session.clinic().patients().createIncomplete("Otra Prueba", "555-000-0002")
                .id();
        copies = chosen.resolve("documentos");
        backups.copier = (source, part) -> {
            written.add(part.getFileName().toString().replace(".part", ""));
            Publisher.copy(source, part);
        };
    }

    private long attach(String name, int length) throws Exception {
        byte[] content = random(length);
        System.arraycopy("%PDF-1.7".getBytes(), 0, content, 0, 8);
        Path folder = Files.createDirectories(temporary.resolve("elegidos"));
        return documents.attach(Files.write(folder.resolve(name), content), patient);
    }

    private String stored(long id) {
        return session.clinic().documentLog().find(id).fileName();
    }

    private Path local(long id) {
        return folders.data().resolve("documents").resolve(stored(id));
    }

    private static void alter(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length / 2] ^= 1;
        Files.write(file, bytes);
    }

    private void check() {
        IntegrityCheck.start(folders, session.clinic().documentLog().expected(),
                session.keys(), clock).await();
    }

    private void nextDay() {
        clock.advance(Duration.ofDays(1));
    }

    private static List<String> backupsIn(Path folder) throws IOException {
        return names(folder).stream().filter(name -> name.endsWith(".sayabbak")).toList();
    }

    @Test
    void theExpectedSizeIsThatOfTheFile() throws Exception {
        for (int length : new int[] {100, (1 << 20) - 1, 1 << 20, (1 << 20) + 1, 3 << 20}) {
            long id = attach("estudio.pdf", length);
            assertEquals(Files.size(local(id)), Documents.storedSize(length), "" + length);
        }
    }

    @Test
    void aSecondBackupCopiesNoDocumentAgain() throws Exception {
        long first = attach("uno.pdf", 2_500_000);
        long second = attach("dos.pdf", 100);
        Backups.Result result = backUp();

        assertArrayEquals(Files.readAllBytes(local(first)),
                Files.readAllBytes(copies.resolve(stored(first))));
        assertEquals(Set.of(stored(first), stored(second)), Set.copyOf(names(copies)));
        // Neither the backups hold them, nor is there a copy beside the local ones.
        assertTrue(Files.size(result.folderFile().orElseThrow()) < 1_500_000);
        assertEquals(List.of(), names(folders.localBackups().resolve("documentos")));

        written.clear();
        nextDay();
        String name = backUp().folderFile().orElseThrow().getFileName().toString();
        assertEquals(List.of(name), written);
    }

    @Test
    void aNewDocumentIsCopiedBeforeTheBackupIsPublished() throws Exception {
        attach("uno.pdf", 100);
        backUp();
        long added = attach("dos.pdf", 100);
        written.clear();
        nextDay();
        String name = backUp().folderFile().orElseThrow().getFileName().toString();

        assertEquals(List.of(stored(added), name), written);

        // If it cannot be copied, there is no new backup in the folder.
        long other = attach("tres.pdf", 100);
        backups.copier = (source, part) -> {
            if (part.getParent().equals(copies.toRealPath())) {
                throw new IOException("ficticio");
            }
            Publisher.copy(source, part);
        };
        List<String> before = backupsIn(chosen);
        nextDay();
        Backups.Result result = backUp();

        assertTrue(result.folderFailed());
        assertFalse(result.noSpace());
        assertEquals(before, backupsIn(chosen));
        assertFalse(names(copies).contains(stored(other)));
        assertTrue(result.localFile().isPresent());
    }

    @Test
    void aCopyOfAnotherSizeIsLeftAloneAndTheBackupIsIncomplete() throws Exception {
        long id = attach("uno.pdf", 100);
        backUp();
        Path copy = copies.resolve(stored(id));
        Files.writeString(copy, "otra cosa");
        written.clear();
        nextDay();

        Backups.Result result = backUp();

        assertEquals(1, result.conflicts());
        assertEquals(0, result.missingOrDamaged());
        assertEquals("otra cosa", Files.readString(copy));
        assertFalse(written.contains(stored(id)));
        assertTrue(result.folderFile().isPresent());
        assertTrue(backups.lastIncomplete());
        assertEquals(List.of("carpeta|incompleta|", "local|correcta|"), rows(
                "SELECT destino, verificacion FROM (SELECT * FROM backups ORDER BY id DESC"
                        + " LIMIT 2) ORDER BY id"));
    }

    private void fillTheDisk(String only) {
        backups.copier = (source, part) -> {
            if (part.toString().contains(only)) {
                Files.writeString(part, "a medias");
                throw new IOException("ficticio");
            }
            Publisher.copy(source, part);
        };
        backups.space = folder -> 0;
    }

    @Test
    void withoutRoomForADocumentNothingHalfMadeIsLeft() throws Exception {
        attach("uno.pdf", 100);
        fillTheDisk(".sayabdoc");

        Backups.Result result = backUp();

        assertTrue(result.folderFailed());
        assertTrue(result.noSpace());
        assertEquals(List.of("documentos"), names(chosen));
        assertEquals(List.of(), names(copies));
        assertTrue(result.localFile().isPresent());
        assertEquals(List.of("carpeta|fallida|", "local|correcta|"),
                rows("SELECT destino, verificacion FROM backups ORDER BY id"));
    }

    @Test
    void withoutRoomForTheBackupNothingHalfMadeIsLeft() throws Exception {
        fillTheDisk("Sayab Respaldos");

        Backups.Result result = backUp();

        assertTrue(result.noSpace());
        assertEquals(List.of(), names(chosen));

        // Nor anywhere: it fails saying why.
        backups.beforeVerifying = file -> {
            throw new IOException("ficticio");
        };
        nextDay();
        BackupException error = assertThrows(BackupException.class, this::backUp);
        assertEquals("La carpeta de respaldo no tiene espacio.", error.getMessage());
        assertEquals(List.of(), names(chosen));
    }

    private record Restored(List<String> missing, DataFolders folders) {
    }

    private Restored restore(Path backup) throws Exception {
        DataFolders target = foldersAt(temporary.resolve("otra-" + System.nanoTime()));
        List<String> missing;
        try (Restore.Prepared prepared = new Restore(target, clock)
                .withPassword(backup, PASSWORD.toCharArray())) {
            missing = prepared.missing().stream().map(Restore.Missing::document).toList();
            prepared.commit();
        }
        return new Restored(missing, target);
    }

    @Test
    void anAlteredCopyIsDetectedWhenRestoring() throws Exception {
        long good = attach("bueno.pdf", 100);
        long bad = attach("alterado.pdf", 2_500_000);
        Path backup = newest();
        alter(copies.resolve(stored(bad)));

        Restored restored = restore(backup);

        assertEquals(List.of("alterado.pdf"), restored.missing());
        assertEquals(List.of(stored(good)),
                names(restored.folders().data().resolve("documents")));
    }

    @Test
    void restoringWithMissingDocumentsFinishesAndListsThem() throws Exception {
        long kept = attach("queda.pdf", 100);
        long lost = attach("perdido.pdf", 100);
        documents.withdraw(lost, "Adjuntado por error");
        Path backup = newest();
        Files.delete(copies.resolve(stored(lost)));
        Files.writeString(copies.resolve("ajeno.txt"), "no está en la lista");

        List<int[]> progress = new ArrayList<>();
        DataFolders target = foldersAt(temporary.resolve("destino"));
        try (Restore.Prepared prepared = new Restore(target, clock).withPassword(backup,
                PASSWORD.toCharArray(), (done, total) -> progress.add(new int[] {done, total}))) {
            assertEquals(List.of("perdido.pdf"),
                    prepared.missing().stream().map(Restore.Missing::document).toList());
            Patients.Data owner = prepared.missing().getFirst().patient();
            assertEquals("Otra Prueba", owner.givenNames());
            prepared.commit();
        }

        assertEquals(2, progress.size());
        assertArrayEquals(new int[] {2, 2}, progress.getLast());
        assertEquals(List.of(stored(kept)), names(target.data().resolve("documents")));
        try (var session = new Access(target.data(), clock)
                .login(USER, PASSWORD.toCharArray())) {
            assertEquals(1, new Backups(session, target, clock).missingOrDamagedDocuments());
        }
    }

    @Test
    void onTheSameComputerTheDocumentsThatAreHereAreUsed() throws Exception {
        long id = attach("uno.pdf", 100);
        Path backup = newest();
        byte[] content = Files.readAllBytes(local(id));
        String name = stored(id);
        Archive.deleteRecursively(copies);
        session.close();

        try (Restore.Prepared prepared = new Restore(folders, clock)
                .withPassword(backup, PASSWORD.toCharArray())) {
            assertEquals(List.of(), prepared.missing());
            prepared.commit();
        }

        assertArrayEquals(content,
                Files.readAllBytes(folders.data().resolve("documents").resolve(name)));
        session = access.login(USER, PASSWORD.toCharArray());
    }

    @Test
    void aVersion2BackupIsStillRestored() throws Exception {
        long id = attach("uno.pdf", 2_500_000);
        Path backup = LegacyBackups.write(chosen, session, folders, clock);

        Restored restored = restore(backup);

        assertEquals(List.of(), restored.missing());
        assertArrayEquals(Files.readAllBytes(local(id)), Files.readAllBytes(
                restored.folders().data().resolve("documents").resolve(stored(id))));
    }

    @Test
    void listingTheFolderOpensNoFile() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "permissions to read cannot be removed on this system");
        long id = attach("uno.pdf", 100);
        backUp();
        Path copy = copies.resolve(stored(id));
        Files.setPosixFilePermissions(copy, Set.of());
        // Control: the file really cannot be read.
        assertThrows(IOException.class, () -> Files.readAllBytes(copy));
        written.clear();
        nextDay();

        Backups.Result result = backUp();

        assertEquals(0, result.conflicts());
        assertFalse(result.folderFailed());
        assertFalse(written.contains(stored(id)));
        Files.setPosixFilePermissions(copy, PosixFilePermissions.fromString("rw-------"));
    }

    @Test
    void checkingWithoutTheWeeklyCheckDecryptsNothing() throws Exception {
        long id = attach("uno.pdf", 100);
        // Same size: only reading it tells.
        alter(local(id));
        assertEquals(0, backups.missingOrDamagedDocuments());
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(local(id), Set.of());
            assertEquals(0, backups.missingOrDamagedDocuments());
            Files.setPosixFilePermissions(local(id),
                    PosixFilePermissions.fromString("rw-------"));
        }

        check();

        assertEquals(1, backups.missingOrDamagedDocuments());
    }

    @Test
    void theCheckIsDueOnceAWeek() throws Exception {
        attach("uno.pdf", 100);
        assertTrue(IntegrityCheck.due(folders, clock.instant()));
        check();
        clock.advance(Duration.ofDays(6));
        assertFalse(IntegrityCheck.due(folders, clock.instant()));
        nextDay();
        assertTrue(IntegrityCheck.due(folders, clock.instant()));
    }

    @Test
    void whatTheCheckFindsMarksTheNextBackupUntilRepaired() throws Exception {
        long id = attach("uno.pdf", 100);
        byte[] good = Files.readAllBytes(local(id));
        alter(local(id));
        check();

        Backups.Result result = backUp();

        assertEquals(1, result.missingOrDamaged());
        assertFalse(written.contains(stored(id)), "a damaged file is not copied");
        Files.write(local(id), good);
        nextDay();
        assertEquals(0, backUp().missingOrDamaged());
        assertTrue(names(copies).contains(stored(id)));
    }

    @Test
    void aFileFoundDamagedWhenCopyingIsNotPublished() throws Exception {
        long id = attach("uno.pdf", 100);
        alter(local(id));

        Backups.Result result = backUp();

        assertEquals(1, result.missingOrDamaged());
        assertEquals(List.of(), names(copies));
        assertEquals(1, backups.missingOrDamagedDocuments());
    }

    @Test
    void aNewFolderGetsEveryDocumentAndTellsHowFarItIs() throws Exception {
        attach("uno.pdf", 100);
        attach("dos.pdf", 100);
        backUp();
        Path other = temporary.resolve("Otra carpeta");
        backups.chooseFolder(other);
        List<String> progress = new ArrayList<>();
        nextDay();

        backups.create(app.sayab.clinic.BackupLog.Kind.MANUAL,
                (done, total) -> progress.add(done + "/" + total));

        assertEquals(List.of("1/2", "2/2"), progress);
        assertEquals(names(copies), names(other.resolve("documentos")));
    }

    /** One backup a day from 1 to 9 March; the clock ends on the 11th. */
    private void nineDays() throws Exception {
        clock.advance(Duration.ofDays(-10));
        for (int i = 0; i < 9; i++) {
            backUp();
            clock.advance(Duration.ofDays(1));
        }
        clock.advance(Duration.ofDays(1));
    }

    @Test
    void backupsWithoutDocumentsArePrunedEvenWhileOneIsMissing() throws Exception {
        long id = attach("uno.pdf", 100);
        nineDays();
        Files.delete(local(id));

        Backups.Result result = backUp();

        assertEquals(1, result.missingOrDamaged());
        assertEquals(7, backupsIn(chosen).size());
        assertEquals(2, backupsIn(folders.localBackups()).size());
        // The copy of the document stays, though no local file is left.
        assertEquals(List.of(stored(id)), names(copies));
    }

    @Test
    void noBackupWithDocumentsIsRemovedWhileOneIsMissing() throws Exception {
        long id = attach("uno.pdf", 100);
        clock.advance(Duration.ofDays(-20));
        List<String> old = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            old.add(LegacyBackups.write(chosen, session, folders, clock).getFileName()
                    .toString());
            nextDay();
        }
        clock.advance(Duration.ofDays(8));
        for (int i = 0; i < 9; i++) {
            backUp();
            nextDay();
        }
        // Both old ones have outlived the rule; it is only kept by the month the newest one.
        assertFalse(backupsIn(chosen).contains(old.getFirst()));

        clock.advance(Duration.ofDays(1));
        String kept = LegacyBackups.write(chosen, session, folders, clock).getFileName()
                .toString();
        byte[] bytes = Files.readAllBytes(local(id));
        Files.delete(local(id));
        for (int i = 0; i < 9; i++) {
            nextDay();
            backUp();
        }
        assertTrue(backupsIn(chosen).contains(kept), "while it is missing");

        Files.write(local(id), bytes);
        nextDay();
        backUp();
        assertFalse(backupsIn(chosen).contains(kept), "once everything is there");
        // The 7 latest days and, by the month rule, the latest of February.
        assertEquals(8, backupsIn(chosen).size());
    }
}
