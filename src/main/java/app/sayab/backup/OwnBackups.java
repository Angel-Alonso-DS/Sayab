package app.sayab.backup;

import app.sayab.security.OpenedKeys;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** The files of a folder that this installation may remove. */
final class OwnBackups {

    static final Pattern NAME =
            Pattern.compile("Sayab-\\d{4}-\\d{2}-\\d{2}-\\d{4}(-\\d+)?\\.sayabbak");

    private OwnBackups() {
    }

    /**
     * Name of a backup, a readable header and a key file authenticated with the current data
     * key: a backup of another installation in the same folder is left alone. The blocks are not
     * decrypted.
     */
    static List<Retention.Dated> in(Path folder, OpenedKeys keys) throws IOException {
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
                        own.add(new Retention.Dated(file, header.created()));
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
