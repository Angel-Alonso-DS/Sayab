package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import app.sayab.clinic.Profile;
import app.sayab.security.Access;
import app.sayab.security.Session;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** P4-07. */
class RetentionTest extends BackupTestBase {

    // The real name of a backup: Windows does not admit the colons of an instant in a path.
    private static Path file(String instant) {
        return Path.of(DateTimeFormatter.ofPattern("'Sayab-'uuuu-MM-dd-HHmm'.sayabbak'")
                .withZone(ZoneOffset.UTC).format(Instant.parse(instant)));
    }

    private static Retention.Dated at(String instant) {
        return new Retention.Dated(file(instant), Instant.parse(instant), false);
    }

    @Test
    void p407TheLatestOfTheLastSevenDaysAndOfTheLastTwelveMonths() {
        List<String> kept = List.of(
                // The last 7 days with a backup, one each; the days need not be consecutive.
                "2026-03-11T18:00:00Z", "2026-03-10T12:00:00Z", "2026-03-09T12:00:00Z",
                "2026-03-08T12:00:00Z", "2026-03-05T12:00:00Z", "2026-03-04T12:00:00Z",
                "2026-03-02T12:00:00Z",
                // Months: February 2026 back to April 2025.
                "2026-02-28T12:00:00Z", "2025-12-31T12:00:00Z", "2025-04-01T12:00:00Z");
        List<String> removed = List.of(
                "2026-03-11T09:00:00Z", "2026-03-10T08:00:00Z", "2026-03-01T12:00:00Z",
                "2026-02-27T12:00:00Z", "2025-12-30T12:00:00Z",
                // Older than the 12 months.
                "2025-03-31T12:00:00Z", "2024-03-11T12:00:00Z");
        List<Retention.Dated> all = new ArrayList<>();
        kept.forEach(date -> all.add(at(date)));
        removed.forEach(date -> all.add(at(date)));

        var result = Retention.keep(all, LocalDate.of(2026, 3, 11), ZoneOffset.UTC);

        assertEquals(kept.stream().map(instant -> file(instant).toString()).sorted().toList(),
                result.stream().map(Path::toString).sorted().toList());
    }

    private static String name(String day) {
        return "Sayab-" + day + "-1000.sayabbak";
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
    void p407OnlyOwnFilesAreRemovedAndEachRemovalIsLogged() throws Exception {
        // Another installation that used the same folder, long ago.
        DataFolders other = foldersAt(temporary.resolve("otra"));
        clock.advance(Duration.ofDays(-60));
        Access.FirstStart start = new Access(other.data(), clock).prepareFirstStart(
                new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"), USER,
                PASSWORD.toCharArray());
        try (Session foreign = start.commit()) {
            Backups theirs = new Backups(foreign, other, clock);
            theirs.chooseFolder(chosen);
            theirs.create(app.sayab.clinic.BackupLog.Kind.MANUAL);
            clock.advance(Duration.ofDays(1));
            theirs.create(app.sayab.clinic.BackupLog.Kind.MANUAL);
        }
        clock.advance(Duration.ofDays(59));
        List<String> foreignFiles = names(chosen);
        Files.writeString(chosen.resolve(name("2020-01-01")), "no es un respaldo");
        Files.writeString(chosen.resolve("notas.txt"), "ajeno");

        nineDays();
        backUp();

        List<String> expected = new ArrayList<>(foreignFiles);
        expected.add(name("2020-01-01"));
        expected.add("notas.txt");
        // The 7 latest days: 4 to 9 March and the 11th.
        for (String day : List.of("04", "05", "06", "07", "08", "09", "11")) {
            expected.add(name("2026-03-" + day));
        }
        assertEquals(expected.stream().sorted().toList(), names(chosen));
        // Removed from the folder: 1 to 3 March. From the local copies: all but the last two.
        assertEquals(List.of("11|"), rows("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'eliminar_respaldo' AND entidad = 'respaldo'"
                + " AND entidad_id IS NOT NULL"));
        assertEquals(List.of(name("2026-03-09"), name("2026-03-11")),
                names(folders.localBackups()));
    }

    /** Every file of the folder loses the permission to be read. */
    private static void forbidReading(Path folder) throws IOException {
        for (String name : names(folder)) {
            Files.setPosixFilePermissions(folder.resolve(name), Set.of());
        }
    }

    @Test
    void p407TheChosenFolderIsAppliedWithoutOpeningAnyFile() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                "permissions to read cannot be removed on this system");
        nineDays();
        forbidReading(chosen);
        // Control: the files really cannot be read.
        assertThrows(IOException.class,
                () -> Files.readAllBytes(chosen.resolve(name("2026-03-09"))));

        backUp();

        List<String> expected = new ArrayList<>();
        for (String day : List.of("04", "05", "06", "07", "08", "09", "11")) {
            expected.add(name("2026-03-" + day));
        }
        assertEquals(expected, names(chosen));
    }

    /** The same on any system: what a file holds plays no part, only its name and size. */
    @Test
    void p407TheChosenFolderIsAppliedByNameAndSize() throws Exception {
        nineDays();
        // The two oldest that are left: both are due after two more days of backups.
        Path first = chosen.resolve(name("2026-03-03"));
        Path second = chosen.resolve(name("2026-03-04"));
        Files.write(first, new byte[(int) Files.size(first)]);
        Files.write(second, new byte[(int) Files.size(second) + 1]);

        backUp();
        clock.advance(Duration.ofDays(1));
        backUp();

        assertFalse(Files.exists(first), "same size: still the recorded backup");
        assertTrue(Files.exists(second), "other size: not the recorded backup");
    }

    @Test
    void p407AfterRestoringTheFormerBackupsOfItsDatabaseAreRecognized() throws Exception {
        clock.advance(Duration.ofDays(-10));
        backUp();
        clock.advance(Duration.ofDays(1));
        backUp();
        clock.advance(Duration.ofDays(1));
        Path restoredFrom = newest();
        session.close();
        try (Restore.Prepared prepared = new Restore(folders, clock)
                .withPassword(restoredFrom, PASSWORD.toCharArray())) {
            prepared.commit();
        }
        session = access.login(USER, PASSWORD.toCharArray());
        backups = new Backups(session, folders, clock);

        for (int i = 0; i < 7; i++) {
            clock.advance(Duration.ofDays(1));
            backUp();
        }

        // 1 and 2 March are recorded and are removed. The one restored from, of the 3rd, is
        // not in its own database, so it stays.
        List<String> expected = new ArrayList<>();
        for (String day : List.of("03", "04", "05", "06", "07", "08", "09", "10")) {
            expected.add(name("2026-03-" + day));
        }
        assertEquals(expected, names(chosen));
    }

    /** Damages the published files that the condition picks. */
    private void damage(Predicate<Path> which) {
        backups.beforeVerifying = file -> {
            if (which.test(file)) {
                byte[] bytes = Files.readAllBytes(file);
                bytes[bytes.length - 1] ^= 1;
                Files.write(file, bytes);
            }
        };
    }

    private List<String> lastRows() throws Exception {
        return rows("SELECT destino, verificacion, estado FROM"
                + " (SELECT * FROM backups ORDER BY id DESC LIMIT 2) ORDER BY id");
    }

    private List<String> deletions() throws Exception {
        return rows("SELECT count(*) FROM registro_actividad"
                + " WHERE accion = 'eliminar_respaldo'");
    }

    @Test
    void p404IfThePublishedFilesDoNotVerifyNothingIsLeftNorRemoved() throws Exception {
        nineDays();
        List<String> folder = names(chosen);
        List<String> local = names(folders.localBackups());
        List<String> deletions = deletions();
        damage(file -> true);

        assertThrows(BackupException.class, this::backUp);

        assertEquals(folder, names(chosen));
        assertEquals(local, names(folders.localBackups()));
        assertEquals(List.of("carpeta|fallida|fallido|", "local|fallida|fallido|"), lastRows());
        assertEquals(deletions, deletions());
    }

    @Test
    void p404IfOnlyTheChosenFolderDoesNotVerifyItKeepsItsOldBackups() throws Exception {
        nineDays();
        List<String> folder = names(chosen);
        damage(file -> file.getParent().getFileName().equals(chosen.getFileName()));

        Backups.Result result = backUp();

        assertTrue(result.folderFailed());
        assertEquals(folder, names(chosen));
        assertEquals(List.of("carpeta|fallida|fallido|", "local|correcta|completado|"),
                lastRows());
    }

    @Test
    void p407NothingIsRemovedIfTheNewBackupFails() throws Exception {
        nineDays();
        List<String> folder = names(chosen);
        List<String> local = names(folders.localBackups());
        // Another connection to the database makes the next backup fail.
        try (var keys = session.keys();
                var second = app.sayab.db.Database.open(folders.data().resolve(
                        app.sayab.db.Database.FILE_NAME), keys.databaseKey())) {
            assertEquals(1, app.sayab.TestData.rows(second.connection(), "SELECT 1").size());
            assertThrows(IOException.class, this::backUp);
        }

        assertEquals(folder, names(chosen));
        assertEquals(local, names(folders.localBackups()));
    }
}
