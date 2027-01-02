package app.sayab.backup;

import app.sayab.clinic.BackupLog;
import app.sayab.security.OpenedKeys;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** The files of a folder that this installation may remove. */
final class OwnBackups {

    static final Pattern NAME =
            Pattern.compile(
            "Sayab-(\\d{4}-\\d{2}-\\d{2}-\\d{4})(?:-(\\d{1,9}))?\\.sayabbak");

    private OwnBackups() {
    }

    /**
     * For the chosen folder: the files that have the name and the size of a backup recorded in
     * the database. No file is opened, because reading one that OneDrive keeps only in the cloud
     * could download it whole. The recorded hash cannot be compared for the same reason. A file
     * that is not recorded is never removed.
     */
    static List<Retention.Dated> recorded(Path folder, List<BackupLog.Recorded> rows)
            throws IOException {
        List<Retention.Dated> own = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                if (!NAME.matcher(name).matches() || !Files.isRegularFile(file)) {
                    continue;
                }
                long size = Files.size(file);
                List<BackupLog.Recorded> matching = rows.stream()
                        .filter(row -> row.fileName().equals(name) && row.size() == size)
                        .toList();
                // If in doubt, it is taken to hold documents.
                matching.stream()
                        .map(BackupLog.Recorded::date)
                        .max(Comparator.naturalOrder())
                        .ifPresent(date -> own.add(new Retention.Dated(file, date, matching
                                .stream().anyMatch(BackupLog.Recorded::withDocuments))));
            }
        }
        return own;
    }

    /**
     * For the local folder: name of a backup, a readable header and a key file authenticated
     * with the current data key. The blocks are not decrypted.
     */
    static List<Retention.Dated> byHeader(Path folder, OpenedKeys keys) throws IOException {
        List<Retention.Dated> own = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                if (!NAME.matcher(file.getFileName().toString()).matches()
                        || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                try (InputStream in = Files.newInputStream(file)) {
                    BackupFormat.Header header = BackupFormat.Header.read(in);
                    if (keys.sameInstallation(header.keyFile())) {
                        own.add(new Retention.Dated(file, header.created(),
                                header.version() == BackupFormat.WITH_DOCUMENTS));
                    }
                } catch (IOException e) {
                    // Not readable or not a backup: not ours to remove.
                    continue;
                }
            }
        }
        return own;
    }
}
