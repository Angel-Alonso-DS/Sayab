package app.sayab.ui;

import app.sayab.AppLog;
import app.sayab.backup.BackupException;
import app.sayab.backup.Backups;
import app.sayab.backup.Restore;
import app.sayab.clinic.BackupLog;
import app.sayab.documents.Documents;
import app.sayab.documents.IntegrityCheck;
import app.sayab.security.Session;
import app.sayab.ui.common.Formats;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * The cycle of a session (design §3): start, first start or login, lock and closing. Everything
 * here runs on the interface thread except the tasks given to the worker.
 */
public final class SessionController {

    public enum State { STARTING, FIRST_START, LOGIN, FOLDER, OPEN, LOCKED, CLOSING, EXITED }

    private enum Intent { LOGOUT, EXIT }

    private static final Logger LOG = Logger.getLogger(SessionController.class.getName());

    private final AppContext context;
    private final IdleLock idle;
    private final ObjectProperty<State> state = new SimpleObjectProperty<>(State.STARTING);
    private final StringProperty startProblem = new SimpleStringProperty();
    /** A message to show once inside: a failed backup or a hint after recovering. */
    private final StringProperty notice = new SimpleStringProperty();
    private final StringProperty unlockError = new SimpleStringProperty();
    private final BooleanProperty unlocking = new SimpleBooleanProperty();
    private final StringProperty unlockWait = new SimpleStringProperty("");
    private final BooleanProperty backingUp = new SimpleBooleanProperty();
    /** How far the copy of documents is; empty while there is none. */
    private final StringProperty backupProgress = new SimpleStringProperty("");
    // Only touched by the worker, and by abandon once the worker is done.
    private IntegrityCheck check;
    private final BooleanProperty discardQuestion = new SimpleBooleanProperty();
    private final StringProperty closeProblem = new SimpleStringProperty();

    private Instant waitUntil;
    private State beforeLock;
    private State beforeClose;
    private Intent intent;
    private Unsaved unsaved;

    public SessionController(AppContext context) {
        this.context = context;
        this.idle = new IdleLock(context.clock());
    }

    public ObjectProperty<State> stateProperty() {
        return state;
    }

    public State state() {
        return state.get();
    }

    public StringProperty startProblemProperty() {
        return startProblem;
    }

    public StringProperty noticeProperty() {
        return notice;
    }

    public StringProperty unlockErrorProperty() {
        return unlockError;
    }

    public BooleanProperty unlockingProperty() {
        return unlocking;
    }

    /** How long until the lock screen takes another attempt; empty when there is no wait. */
    public StringProperty unlockWaitProperty() {
        return unlockWait;
    }

    /** True while the backup of the first lock of the day is being made. */
    public BooleanProperty backingUpProperty() {
        return backingUp;
    }

    public StringProperty backupProgressProperty() {
        return backupProgress;
    }

    public BooleanProperty discardQuestionProperty() {
        return discardQuestion;
    }

    public StringProperty closeProblemProperty() {
        return closeProblem;
    }

    /** What closing must not lose without asking; null when there is nothing. */
    public void unsaved(Unsaved current) {
        this.unsaved = current;
    }

    /** A restoration cut halfway is finished or undone before anything looks at the data. */
    public void start() {
        context.worker().run(() -> {
            new Restore(context.folders(), context.clock()).recoverInterrupted();
            return context.access().installed();
        }, installed -> state.set(installed ? State.LOGIN : State.FIRST_START),
                error -> startProblem.set(Messages.of(error)));
    }

    /**
     * To be run by the worker right after logging in: files without a row are set aside before
     * anything else (D-035).
     *
     * @return whether a backup folder has to be asked for
     */
    public boolean enter(Session session) {
        context.session(session);
        Documents.open(session, context.folders());
        checkDocuments();
        Optional<Path> folder = context.backups().folder();
        return folder.isEmpty() || !Files.isDirectory(folder.get());
    }

    // Once a week, on a thread of its own: nothing waits for it (D-054).
    private void checkDocuments() {
        if (check != null && check.running()) {
            return;
        }
        Session session = context.session();
        var documents = session.clinic().documentLog().expected();
        if (!documents.isEmpty()
                && IntegrityCheck.due(context.folders(), context.clock().instant())) {
            check = IntegrityCheck.start(context.folders(), documents, session.keys(),
                    context.clock());
        }
    }

    private void stopCheck() {
        if (check != null) {
            check.stop();
            check = null;
        }
    }

    private Backups.Result backUp() throws BackupException {
        try {
            return context.backups().create(BackupLog.Kind.AUTOMATIC,
                    (done, total) -> context.worker().onInterface(() -> backupProgress.set(
                            "Copiando documentos: " + Formats.number(done) + " de "
                                    + Formats.number(total))));
        } finally {
            context.worker().onInterface(() -> backupProgress.set(""));
        }
    }

    /** On the interface thread, with what {@link #enter} returned. */
    public void entered(boolean needsFolder) {
        idle.reset();
        state.set(needsFolder ? State.FOLDER : State.OPEN);
    }

    public void folderChosen() {
        state.set(State.OPEN);
    }

    /** A key or the mouse. It does not revive a session whose time has already passed. */
    public void activity() {
        if (lockable() && idle.expired()) {
            lock();
        } else {
            idle.reset();
        }
    }

    /** Called every second: locks when idle, and counts a wait down. */
    public void tick() {
        if (lockable() && idle.expired()) {
            lock();
        }
        countDown();
    }

    private Duration waitLeft() {
        return waitUntil == null ? Duration.ZERO
                : Duration.between(context.clock().instant(), waitUntil);
    }

    private void countDown() {
        Duration left = waitLeft();
        if (left.isPositive()) {
            unlockError.set(null);
        }
        unlockWait.set(Messages.waiting(left));
    }

    private boolean lockable() {
        return state() == State.OPEN || state() == State.FOLDER;
    }

    public void lock() {
        if (!lockable()) {
            return;
        }
        beforeLock = state();
        unlockError.set(null);
        waitUntil = null;
        unlockWait.set("");
        state.set(State.LOCKED);
        // At the first lock of a day without a backup, one is made meanwhile.
        context.worker().run(() -> {
            checkDocuments();
            Backups backups = context.backups();
            if (!backups.dueOnLock()) {
                return Optional.<Backups.Result>empty();
            }
            context.worker().onInterface(() -> backingUp.set(true));
            return Optional.of(backUp());
        }, result -> {
            backingUp.set(false);
            result.flatMap(SessionController::problem).ifPresent(notice::set);
        }, error -> {
            backingUp.set(false);
            notice.set("El respaldo automático falló. " + Messages.of(error));
        });
    }

    /** The array is wiped once used. */
    public void unlock(char[] password) {
        if (state() != State.LOCKED || unlocking.get() || waitLeft().isPositive()) {
            Arrays.fill(password, '\0');
            return;
        }
        unlocking.set(true);
        unlockError.set(null);
        context.worker().run(() -> {
            try {
                context.session().verifyPassword(password);
                return null;
            } finally {
                Arrays.fill(password, '\0');
            }
        }, ignored -> {
            unlocking.set(false);
            // The window may have been asked to close meanwhile.
            if (state() == State.LOCKED) {
                idle.reset();
                state.set(beforeLock);
            }
        }, error -> {
            unlocking.set(false);
            unlockError.set(Messages.of(error));
            askWait();
        });
    }

    // After a failure: whether the next attempt has to wait.
    private void askWait() {
        context.worker().run(() -> context.access().retryAfter(), remaining -> {
            waitUntil = context.clock().instant().plus(remaining);
            countDown();
        }, error -> unlockError.set(Messages.of(error)));
    }

    public void requestLogout() {
        request(Intent.LOGOUT);
    }

    /** The window was asked to close. */
    public void requestExit() {
        request(Intent.EXIT);
    }

    private void request(Intent wanted) {
        if (state() == State.CLOSING || state() == State.EXITED || discardQuestion.get()) {
            return;
        }
        intent = wanted;
        if (state() != State.LOCKED && !lockable()) {
            if (wanted == Intent.EXIT) {
                state.set(State.EXITED);
            }
            return;
        }
        if (unsaved != null && unsaved.dirty() && unsaved.draftSave().isEmpty()) {
            discardQuestion.set(true);
        } else {
            close();
        }
    }

    public void discardAndClose() {
        discardQuestion.set(false);
        close();
    }

    public void keepEditing() {
        discardQuestion.set(false);
    }

    // The draft is kept and the backup made before the session ends (RQ-35).
    private void close() {
        Optional<Runnable> draft = unsaved != null && unsaved.dirty()
                ? unsaved.draftSave() : Optional.empty();
        beforeClose = state();
        closeProblem.set(null);
        state.set(State.CLOSING);
        context.worker().run(() -> {
            draft.ifPresent(Runnable::run);
            return backUp();
        }, result -> problem(result).ifPresentOrElse(closeProblem::set, this::finish),
                error -> closeProblem.set("No se pudo hacer el respaldo. " + Messages.of(error)));
    }

    static Optional<String> problem(Backups.Result result) {
        if (result.folderFailed()) {
            return Optional.of((result.noSpace() ? Backups.NO_SPACE
                    : "El respaldo no se pudo guardar en la carpeta elegida.")
                    + " Quedó una copia en esta computadora.");
        }
        List<String> problems = new ArrayList<>();
        int missing = result.missingOrDamaged();
        if (missing > 0) {
            problems.add("El respaldo se guardó, pero " + (missing == 1
                    ? "1 documento falta o está dañado."
                    : Formats.number(missing) + " documentos faltan o están dañados."));
        }
        int conflicts = result.conflicts();
        if (conflicts > 0) {
            problems.add("En la carpeta de respaldo hay " + (conflicts == 1
                    ? "1 documento que no coincide con el de esta computadora."
                    : Formats.number(conflicts)
                            + " documentos que no coinciden con los de esta computadora."));
        }
        return problems.isEmpty() ? Optional.empty() : Optional.of(String.join(" ", problems));
    }

    /** Closes despite the problem that was shown. */
    public void closeAnyway() {
        if (state() == State.CLOSING && closeProblem.get() != null) {
            closeProblem.set(null);
            finish();
        }
    }

    public void cancelClose() {
        if (state() == State.CLOSING && closeProblem.get() != null) {
            closeProblem.set(null);
            state.set(beforeClose);
        }
    }

    private void finish() {
        context.worker().run(() -> {
            stopCheck();
            context.session().close();
            context.session(null);
            return null;
        }, ignored -> ended(), error -> {
            AppLog.failure(LOG, "Session not closed", error);
            ended();
        });
    }

    private void ended() {
        unsaved = null;
        notice.set(null);
        state.set(intent == Intent.EXIT ? State.EXITED : State.LOGIN);
    }

    /** For a failure after a restoration was committed: the data are there, log in normally. */
    public void toLogin(String message) {
        notice.set(message);
        state.set(State.LOGIN);
    }

    /** Never shown to the user: lets the worker close what a test or a failure left open. */
    public void abandon() {
        stopCheck();
        if (context.hasSession()) {
            context.session().close();
            context.session(null);
        }
    }
}
