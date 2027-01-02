package app.sayab.backup;

import app.sayab.clinic.BackupLog;
import app.sayab.documents.IntegrityCheck;
import app.sayab.security.Access;
import app.sayab.security.Session;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;

/**
 * Run by {@code MemoryTest} in its own process with a small heap. Arguments: the roots of the
 * installation and of the restoration, the chosen folder, the user and the password.
 */
public final class MemoryProbe {

    private MemoryProbe() {
    }

    public static void main(String[] args) throws Exception {
        Clock clock = Clock.systemDefaultZone();
        DataFolders folders = BackupTestBase.foldersAt(Path.of(args[0]));
        Path backup;
        try (Session session = new Access(folders.data(), clock)
                .login(args[3], args[4].toCharArray())) {
            Backups backups = new Backups(session, folders, clock);
            backups.chooseFolder(Path.of(args[2]));
            backup = backups.create(BackupLog.Kind.MANUAL).folderFile().orElseThrow();
            // The weekly check reads every document, a block at a time.
            IntegrityCheck.start(folders, session.clinic().documentLog().expected(),
                    session.keys(), clock).await();
            System.out.println("damaged " + backups.missingOrDamagedDocuments());
        }
        Restore restore = new Restore(BackupTestBase.foldersAt(Path.of(args[1])), clock);
        try (Restore.Prepared prepared =
                restore.withPassword(backup, args[4].toCharArray())) {
            prepared.commit();
        }
        System.out.println("streamed " + Files.size(backup));
        // The control: this heap cannot hold the file.
        try {
            byte[] whole = Files.readAllBytes(backup);
            System.out.println("loaded " + Map.of("size", whole.length));
        } catch (OutOfMemoryError e) {
            System.out.println("whole file does not fit");
        }
    }
}
