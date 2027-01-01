package app.sayab.ui.access;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BrowseStartTest {

    @TempDir
    Path temporary;

    @Test
    void theBackupFolderThenThatOfOneDriveThenThePersonalOne() throws IOException {
        Path home = temporary.resolve("personal");
        Path oneDrive = temporary.resolve("OneDrive");
        Path backups = oneDrive.resolve("Sayab Respaldos");

        assertEquals(home, FirstStartModel.browseStart(Optional.empty(), home));
        assertEquals(home, FirstStartModel.browseStart(Optional.of(backups), home));
        Files.createDirectory(oneDrive);
        assertEquals(oneDrive, FirstStartModel.browseStart(Optional.of(backups), home));
        Files.createDirectory(backups);
        assertEquals(backups, FirstStartModel.browseStart(Optional.of(backups), home));
    }
}
