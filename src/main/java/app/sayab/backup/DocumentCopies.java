package app.sayab.backup;

import app.sayab.clinic.DocumentLog;
import app.sayab.documents.Documents;
import app.sayab.security.OpenedKeys;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * The one copy of each document in the chosen folder, byte for byte as it is on this computer,
 * where it is already encrypted (D-054). Nothing here is ever overwritten nor removed.
 */
final class DocumentCopies {

    static final String FOLDER = "documentos";

    private static final Logger LOG = Logger.getLogger(DocumentCopies.class.getName());

    /** A copy that does not verify: the file of this computer is damaged. */
    private static final class Damaged extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * @param conflicts documents that are in the folder with another size
     * @param damaged local files whose copy did not verify
     */
    record Outcome(int conflicts, List<String> damaged) {
    }

    private DocumentCopies() {
    }

    /**
     * Copies the documents that the folder lacks. Only names and sizes are looked at: reading a
     * file that OneDrive keeps in the cloud would download it (H1).
     *
     * @param unusable local files that must not be copied
     */
    static Outcome copy(Path chosen, Path local, List<DocumentLog.Expected> documents,
            Set<String> unusable, OpenedKeys keys, Publisher.Copier copier,
            Backups.Progress progress) throws IOException {
        if (!Files.isDirectory(chosen)) {
            // It is not made again: it may have moved, and OneDrive would not see a new one.
            throw new NoSuchFileException(FOLDER);
        }
        Path folder = chosen.resolve(FOLDER);
        Map<String, Long> present = sizes(folder);
        List<DocumentLog.Expected> wanted = new ArrayList<>();
        int conflicts = 0;
        for (DocumentLog.Expected document : documents) {
            Long size = present.get(document.fileName());
            if (size == null) {
                if (!unusable.contains(document.fileName())) {
                    wanted.add(document);
                }
            } else if (size != Documents.storedSize(document.size())) {
                conflicts++;
                // Only the identifier: a document tells about a patient.
                LOG.warning("Another file in the backup folder for document " + document.id());
            }
        }
        List<String> damaged = new ArrayList<>();
        if (!wanted.isEmpty()) {
            Files.createDirectories(folder);
        }
        int done = 0;
        for (DocumentLog.Expected document : wanted) {
            progress.report(++done, wanted.size());
            try {
                Publisher.publish(local.resolve(document.fileName()), folder,
                        document.fileName(), copier, part -> verify(part, document, keys));
            } catch (Damaged e) {
                damaged.add(document.fileName());
            } catch (FileAlreadyExistsException e) {
                // Appeared meanwhile, synchronized by OneDrive: the next backup looks at it.
                LOG.warning("A document appeared while it was being copied: " + document.id());
                conflicts++;
            }
        }
        return new Outcome(conflicts, damaged);
    }

    /** The size of each file of the folder, without opening any. */
    private static Map<String, Long> sizes(Path folder) throws IOException {
        Map<String, Long> sizes = new HashMap<>();
        if (!Files.isDirectory(folder)) {
            return sizes;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                sizes.put(file.getFileName().toString(), Files.isRegularFile(file,
                        LinkOption.NOFOLLOW_LINKS) ? Files.size(file) : -1L);
            }
        }
        return sizes;
    }

    // Before the copy gets its name: a bad file with the final one could never be replaced.
    private static void verify(Path part, DocumentLog.Expected document, OpenedKeys keys)
            throws IOException {
        if (!Documents.isIntactCopy(part, document.fileName(), keys::documentFileKey,
                document.hash())) {
            throw new Damaged();
        }
    }
}
