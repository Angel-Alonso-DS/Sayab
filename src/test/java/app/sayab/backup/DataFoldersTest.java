package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P4-01. The paths are those of this system; the variables are simulated. */
class DataFoldersTest {

    @TempDir
    Path base;

    private static void siblings(DataFolders folders, Path root) {
        assertEquals(root, folders.root());
        assertEquals(root.resolve("datos"), folders.data());
        assertEquals(root.resolve("respaldos-locales"), folders.localBackups());
        assertEquals(root.resolve("tmp"), folders.tmp());
    }

    @Test
    void p401Windows() {
        DataFolders folders = DataFolders.resolve(Map.of(
                "LOCALAPPDATA", base.resolve("Local").toString(),
                "OneDrive", base.resolve("OneDrive").toString()), "Windows 11", base);

        siblings(folders, base.resolve("Local/Sayab"));
        assertEquals(base.resolve("Local/Sayab/logs"), folders.logs());
        assertEquals(Optional.of(base.resolve("OneDrive/Sayab Respaldos")),
                folders.suggestedBackupFolder());
        siblings(DataFolders.resolve(Map.of(), "Windows 11", base),
                base.resolve("AppData/Local/Sayab"));
    }

    @Test
    void p401LinuxWithAndWithoutVariables() {
        DataFolders plain = DataFolders.resolve(Map.of(), "Linux", base);
        siblings(plain, base.resolve(".local/share/sayab"));
        assertEquals(base.resolve(".local/state/sayab"), plain.logs());
        assertTrue(plain.suggestedBackupFolder().isEmpty());

        DataFolders xdg = DataFolders.resolve(Map.of(
                "XDG_DATA_HOME", base.resolve("datos-xdg").toString(),
                "XDG_STATE_HOME", base.resolve("estado-xdg").toString()), "Linux", base);
        siblings(xdg, base.resolve("datos-xdg/sayab"));
        assertEquals(base.resolve("estado-xdg/sayab"), xdg.logs());

        // XDG ignores relative values.
        siblings(DataFolders.resolve(Map.of("XDG_DATA_HOME", "relativa"), "Linux", base),
                base.resolve(".local/share/sayab"));
    }

    @Test
    void p401SayabHomeReplacesTheRootOnAnySystem() {
        for (String system : new String[] {"Windows 11", "Linux"}) {
            DataFolders folders = DataFolders.resolve(Map.of(
                    "SAYAB_HOME", base.resolve("propia").toString(),
                    "LOCALAPPDATA", base.resolve("Local").toString()), system, base);
            siblings(folders, base.resolve("propia"));
            assertEquals(base.resolve("propia/logs"), folders.logs());
        }
    }

    @Test
    void aPrototypeBuildKeepsItsDataApart() {
        Path home = Path.of("casa");

        DataFolders windows = DataFolders.resolve(Map.of(), "Windows 11", home, true);
        DataFolders linux = DataFolders.resolve(Map.of(), "Linux", home, true);

        assertEquals("Sayab-Prototipo", windows.root().getFileName().toString());
        assertEquals("sayab-prototipo", linux.root().getFileName().toString());
        assertNotEquals(DataFolders.resolve(Map.of(), "Linux", home).root(), linux.root());
    }
}
