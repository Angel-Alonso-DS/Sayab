package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The last step of a backup, when the target may have appeared since it was checked. */
class BackupPublishTest {

    @TempDir
    Path directory;

    @Test
    void publishesUnderTheFinalName() throws Exception {
        Path partial = Files.writeString(directory.resolve("backup.part"), "nuevo");
        Path target = directory.resolve("copia.sayabbak");

        BackupService.publish(partial, target);

        assertEquals("nuevo", Files.readString(target));
    }

    @Test
    void neverOverwritesAFileThatAppearedMeanwhile() throws Exception {
        Path partial = Files.writeString(directory.resolve("backup.part"), "nuevo");
        Path target = Files.writeString(directory.resolve("copia.sayabbak"), "anterior");

        assertThrows(FileAlreadyExistsException.class,
                () -> BackupService.publish(partial, target));
        // The fallback for file systems without hard links behaves the same way.
        assertThrows(FileAlreadyExistsException.class,
                () -> BackupService.copyToNewFile(partial, target));

        assertEquals("anterior", Files.readString(target));
    }

    @Test
    void fallbackCopiesIntoANewFile() throws Exception {
        Path partial = Files.writeString(directory.resolve("backup.part"), "nuevo");
        Path target = directory.resolve("copia.sayabbak");

        BackupService.copyToNewFile(partial, target);

        assertEquals("nuevo", Files.readString(target));
    }
}
