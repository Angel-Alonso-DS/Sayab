package app.sayab.documents;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.backup.DataFolders;
import app.sayab.clinic.ClinicException;
import app.sayab.clinic.DocumentLog;
import app.sayab.security.Session;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * The documents of an open session (RQ-26, RQ-28). Each one is an encrypted file in the data
 * folder and a row in the database. Plaintext only exists in memory.
 */
public final class Documents {

    /** The largest file that can be attached: 50 MiB. */
    public static final int MAX_SIZE = 50 * 1024 * 1024;

    private static final Logger LOG = Logger.getLogger(Documents.class.getName());
    // A file has no row for a moment while it is attached: the quarantine must not see it then.
    private static final Object FILES = new Object();

    /** A document read back. The caller may wipe the bytes once shown. */
    public record Content(String name, String mimeType, byte[] bytes) {

        @Override
        public String toString() {
            return "Document content";
        }
    }

    private final Session session;
    private final DataFolders folders;

    private Documents(Session session, DataFolders folders) {
        this.session = session;
        this.folders = folders;
    }

    /**
     * To be called right after logging in, before anything else is done with the session: files
     * that a cut left without a row are set aside first.
     */
    public static Documents open(Session session, DataFolders folders) {
        ThreadGuard.check();
        Documents documents = new Documents(session, folders);
        documents.quarantineOrphans();
        return documents;
    }

    /** Attaches a file to the record of a patient. */
    public long attach(Path source, long patientId) throws DocumentException {
        return attach(source, patientId, null, null);
    }

    /** Attaches a file to a draft note of the patient. */
    public long attachToNote(Path source, long patientId, long noteId) throws DocumentException {
        return attach(source, patientId, noteId, null);
    }

    /** Attaches a file to a draft addendum of a note of the patient. */
    public long attachToAddendum(Path source, long patientId, long addendumId)
            throws DocumentException {
        return attach(source, patientId, null, addendumId);
    }

    private long attach(Path source, long patientId, Long noteId, Long addendumId)
            throws DocumentException {
        ThreadGuard.check();
        DocumentLog log = log();
        byte[] content = load(source);
        try {
            FileType type = FileType.of(content).orElseThrow(() -> new DocumentException(
                    "Solo se pueden adjuntar archivos PDF, JPG o PNG."));
            synchronized (FILES) {
                Files.createDirectories(folder());
                DocumentFile.Written written = DocumentFile.write(folder(), content, session);
                boolean stored = false;
                try {
                    long id = log.add(new DocumentLog.NewDocument(patientId, noteId, addendumId,
                            source.getFileName().toString(), written.name(), content.length,
                            written.hash(), type.mimeType));
                    stored = true;
                    return id;
                } finally {
                    if (!stored) {
                        discard(written.name());
                    }
                }
            }
        } catch (IOException e) {
            AppLog.failure(LOG, "Document not stored", e);
            throw new DocumentException("No se pudo guardar el documento.");
        } finally {
            Arrays.fill(content, (byte) 0);
        }
    }

    private static byte[] load(Path source) throws DocumentException {
        byte[] content;
        try (InputStream in = Files.newInputStream(source)) {
            content = in.readNBytes(MAX_SIZE + 1);
        } catch (IOException e) {
            // Its message carries the path: only the class is logged.
            AppLog.failure(LOG, "Chosen file not readable", e);
            throw new DocumentException("No se pudo leer el archivo elegido.");
        }
        if (content.length > MAX_SIZE) {
            Arrays.fill(content, (byte) 0);
            throw new DocumentException("El archivo pasa del límite de 50 MB.");
        }
        return content;
    }

    /** Removes the file just written, unless its row did get stored. */
    private void discard(String name) {
        try {
            if (!log().fileNames().contains(name)) {
                Files.delete(folder().resolve(name));
            }
        } catch (IOException | ClinicException e) {
            // It stays and is set aside at the next login.
            AppLog.failure(LOG, "Unused document file not removed", e);
        }
    }

    /** The documents of a patient, the oldest first. */
    public List<DocumentLog.Entry> list(long patientId, boolean includeWithdrawn) {
        return log().list(patientId, includeWithdrawn);
    }

    /** Decrypts in memory. Withdrawn documents can still be read. */
    public Content read(long id) throws DocumentException {
        ThreadGuard.check();
        DocumentLog.Entry entry = log().find(id);
        if (!DocumentFile.NAME.matcher(entry.fileName()).matches()) {
            throw DocumentException.damaged();
        }
        try {
            return new Content(entry.name(), entry.mimeType(), DocumentFile.read(
                    folder().resolve(entry.fileName()), session, entry.hash(), MAX_SIZE));
        } catch (IOException e) {
            AppLog.failure(LOG, "Document not readable", e);
            throw new DocumentException("No se pudo leer el documento.");
        }
    }

    /**
     * How many documents, withdrawn ones included, have their file missing or damaged: every
     * block is authenticated and the hash compared. It reads all the documents, so its time
     * grows with their size; it is not for the thread of the interface.
     */
    public static int countMissingOrDamaged(Session session, DataFolders folders) {
        ThreadGuard.check();
        Path folder = folders.data().resolve(DataFolders.DOCUMENTS);
        int count = 0;
        for (Map.Entry<String, String> row
                : session.clinic().documentLog().hashes().entrySet()) {
            boolean intact = false;
            try {
                Path file = folder.resolve(row.getKey());
                intact = DocumentFile.NAME.matcher(row.getKey()).matches()
                        && Files.isRegularFile(file)
                        && DocumentFile.isIntact(file, session, row.getValue());
            } catch (IOException e) {
                // What cannot be read now is not known to be good.
                AppLog.failure(LOG, "Document not readable", e);
            }
            if (!intact) {
                count++;
            }
        }
        return count;
    }

    /** The file is kept. */
    public void withdraw(long id, String reason) {
        log().withdraw(id, reason);
    }

    /**
     * Moves every file of the documents folder that has no row to the quarantine folder. Nothing
     * is deleted nor overwritten, and a file that cannot be moved now is tried again later.
     *
     * @return how many files were moved
     */
    public int quarantineOrphans() {
        synchronized (FILES) {
            if (!Files.isDirectory(folder())) {
                return 0;
            }
            Set<String> known = log().fileNames();
            int moved = 0;
            try (Stream<Path> files = Files.walk(folder())) {
                for (Path file : (Iterable<Path>) files::iterator) {
                    String name = folder().relativize(file).toString().replace('\\', '/');
                    if (Files.isDirectory(file) || known.contains(name)) {
                        continue;
                    }
                    try {
                        Files.createDirectories(folders.quarantine());
                        Files.move(file, free(file.getFileName().toString()));
                        moved++;
                    } catch (IOException e) {
                        AppLog.failure(LOG, "Orphan file not moved", e);
                    }
                }
            } catch (IOException e) {
                AppLog.failure(LOG, "Documents folder not readable", e);
            }
            if (moved > 0) {
                // Only the number: a name may say something about a patient.
                LOG.warning("Files without a row moved to quarantine: " + moved);
            }
            return moved;
        }
    }

    private Path free(String name) {
        Path target = folders.quarantine().resolve(name);
        for (int i = 2; Files.exists(target); i++) {
            target = folders.quarantine().resolve(i + "-" + name);
        }
        return target;
    }

    private Path folder() {
        return folders.data().resolve(DataFolders.DOCUMENTS);
    }

    private DocumentLog log() {
        return session.clinic().documentLog();
    }
}
