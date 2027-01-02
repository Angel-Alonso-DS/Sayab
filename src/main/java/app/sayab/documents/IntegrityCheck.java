package app.sayab.documents;

import app.sayab.AppLog;
import app.sayab.backup.DataFolders;
import app.sayab.clinic.DocumentLog;
import app.sayab.security.OpenedKeys;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * Which documents of this computer cannot be used (D-036, D-054). Whether each file exists and
 * has its size is looked at every time, without opening it. Once a week all of them are also
 * authenticated, on a thread of its own that only reads files and never touches the database.
 * What it finds damaged is kept in a small file of the data folder, which holds identifiers of
 * files and no clinical data.
 */
public final class IntegrityCheck {

    static final String STATE = "revision-documentos.txt";
    static final Duration EVERY = Duration.ofDays(7);

    private static final Logger LOG = Logger.getLogger(IntegrityCheck.class.getName());
    // The state is read and written by the worker and by the checking thread.
    private static final Object LOCK = new Object();

    private record State(Optional<Instant> checked, Set<String> damaged) {
    }

    private final Thread thread;
    private volatile boolean stopped;

    private IntegrityCheck(DataFolders folders, List<DocumentLog.Expected> documents,
            OpenedKeys keys, Clock clock) {
        thread = new Thread(() -> run(folders, documents, keys, clock), "sayab-revision");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
    }

    /** Whether a week has passed since all the documents were last authenticated. */
    public static boolean due(DataFolders folders, Instant now) {
        return read(folders).checked()
                .map(last -> Duration.between(last, now).compareTo(EVERY) >= 0
                        || last.isAfter(now))
                .orElse(true);
    }

    /** Authenticates every document in the background. It closes the keys when done. */
    public static IntegrityCheck start(DataFolders folders,
            List<DocumentLog.Expected> documents, OpenedKeys keys, Clock clock) {
        IntegrityCheck check = new IntegrityCheck(folders, List.copyOf(documents), keys, clock);
        check.thread.start();
        return check;
    }

    public boolean running() {
        return thread.isAlive();
    }

    public void await() {
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Leaves it for another day, after the file being read. */
    public void stop() {
        stopped = true;
        await();
    }

    private void run(DataFolders folders, List<DocumentLog.Expected> documents,
            OpenedKeys keys, Clock clock) {
        try (keys) {
            Set<String> damaged = new TreeSet<>();
            Set<String> looked = new TreeSet<>();
            for (DocumentLog.Expected document : documents) {
                if (stopped) {
                    return;
                }
                looked.add(document.fileName());
                // A file that is not there is seen every time without this.
                if (sized(folders, document) && !intact(folders, document, keys)) {
                    damaged.add(document.fileName());
                }
            }
            synchronized (LOCK) {
                // What was noted meanwhile about other files stays.
                read(folders).damaged().stream()
                        .filter(name -> !looked.contains(name))
                        .forEach(damaged::add);
                write(folders, new State(Optional.of(clock.instant()), damaged));
            }
            if (!damaged.isEmpty()) {
                LOG.warning("Documents damaged: " + damaged.size());
            }
        } catch (RuntimeException e) {
            AppLog.failure(LOG, "Documents not checked", e);
        }
    }

    /**
     * The files of the documents that are missing, have another size or were found damaged. No
     * file is opened.
     */
    public static Set<String> unusable(DataFolders folders,
            List<DocumentLog.Expected> documents) {
        Set<String> damaged = read(folders).damaged();
        Set<String> unusable = new LinkedHashSet<>();
        for (DocumentLog.Expected document : documents) {
            if (!sized(folders, document) || damaged.contains(document.fileName())) {
                unusable.add(document.fileName());
            }
        }
        return unusable;
    }

    /** As {@link #unusable}, after reading again the files that were found damaged. */
    public static Set<String> recheck(DataFolders folders,
            List<DocumentLog.Expected> documents, OpenedKeys keys) {
        Set<String> damaged = read(folders).damaged();
        Set<String> repaired = new TreeSet<>();
        for (DocumentLog.Expected document : documents) {
            if (damaged.contains(document.fileName()) && sized(folders, document)
                    && intact(folders, document, keys)) {
                repaired.add(document.fileName());
            }
        }
        if (!repaired.isEmpty()) {
            synchronized (LOCK) {
                State state = read(folders);
                state.damaged().removeAll(repaired);
                write(folders, state);
            }
        }
        return unusable(folders, documents);
    }

    /** Notes files found damaged outside the weekly check. */
    public static void record(DataFolders folders, Collection<String> names) {
        if (names.isEmpty()) {
            return;
        }
        synchronized (LOCK) {
            State state = read(folders);
            state.damaged().addAll(names);
            write(folders, state);
        }
    }

    private static Path file(DataFolders folders, DocumentLog.Expected document) {
        return folders.data().resolve(DataFolders.DOCUMENTS).resolve(document.fileName());
    }

    private static boolean sized(DataFolders folders, DocumentLog.Expected document) {
        if (!Documents.isFileName(document.fileName())) {
            return false;
        }
        Path file = file(folders, document);
        try {
            return Files.isRegularFile(file)
                    && Files.size(file) == Documents.storedSize(document.size());
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean intact(DataFolders folders, DocumentLog.Expected document,
            OpenedKeys keys) {
        try {
            return Documents.isIntact(file(folders, document), keys::documentFileKey,
                    document.hash());
        } catch (IOException e) {
            // What cannot be read now is not known to be good.
            AppLog.failure(LOG, "Document not readable", e);
            return false;
        }
    }

    // One line with the date of the last whole check, or a dash, and one per damaged file.
    private static State read(DataFolders folders) {
        synchronized (LOCK) {
            Path state = folders.data().resolve(STATE);
            Optional<Instant> checked = Optional.empty();
            Set<String> damaged = new TreeSet<>();
            if (Files.isRegularFile(state)) {
                try {
                    List<String> lines = Files.readAllLines(state, StandardCharsets.UTF_8);
                    lines.stream().skip(1).filter(Documents::isFileName).forEach(damaged::add);
                    if (!lines.isEmpty() && !lines.getFirst().equals("-")) {
                        checked = Optional.of(Instant.parse(lines.getFirst()));
                    }
                } catch (IOException | DateTimeParseException e) {
                    // It is made again by the next check.
                    AppLog.failure(LOG, "State of the check not readable", e);
                }
            }
            return new State(checked, damaged);
        }
    }

    private static void write(DataFolders folders, State state) {
        StringBuilder text = new StringBuilder(
                state.checked().map(Instant::toString).orElse("-")).append('\n');
        state.damaged().forEach(name -> text.append(name).append('\n'));
        Path target = folders.data().resolve(STATE);
        Path part = folders.data().resolve(STATE + ".tmp");
        try {
            Files.writeString(part, text, StandardCharsets.UTF_8);
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            AppLog.failure(LOG, "State of the check not written", e);
        }
    }
}
