package app.sayab.ui;

import app.sayab.AppLog;
import app.sayab.clinic.ClinicException;
import app.sayab.security.AccessException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Logger;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;

/**
 * The only thread that touches the database and the disk, one task at a time. Results come back
 * through the executor of the interface.
 */
public final class Worker implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Worker.class.getName());

    private final ExecutorService thread =
            Executors.newSingleThreadExecutor(task -> new Thread(task, "sayab-worker"));
    private final Executor ui;
    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper();
    private int pending;

    public Worker(Executor ui) {
        this.ui = ui;
    }

    /** True while some task has not reported back. */
    public ReadOnlyBooleanProperty busyProperty() {
        return busy.getReadOnlyProperty();
    }

    public boolean busy() {
        return busy.get();
    }

    /** To be called on the interface thread, where one of the two consumers then runs. */
    public <T> void run(Callable<T> task, Consumer<? super T> onSuccess,
            Consumer<? super Throwable> onFailure) {
        pending++;
        busy.set(true);
        thread.execute(() -> {
            try {
                T result = task.call();
                report(() -> onSuccess.accept(result));
            } catch (Throwable e) {
                // Errors too: a task that ran out of memory must still report back.
                if (expected(e)) {
                    AppLog.refusal(LOG, "Task refused", e);
                } else {
                    AppLog.failure(LOG, "Task failed", e);
                }
                report(() -> onFailure.accept(e));
            }
        });
    }

    // What the user is told about and can put right.
    private static boolean expected(Throwable error) {
        return error instanceof ClinicException.SlotTaken
                || error instanceof ClinicException.MissingData
                || error instanceof ClinicException.NotAllowed
                || error instanceof ClinicException.DuplicateCurp
                || error instanceof AccessException.WrongCredentials
                || error instanceof AccessException.WrongRecoveryCode
                || error instanceof AccessException.Wait
                || error instanceof AccessException.NotAccepted;
    }

    /** Lets a running task tell the interface something before it finishes. */
    public void onInterface(Runnable notice) {
        ui.execute(notice);
    }

    private void report(Runnable outcome) {
        ui.execute(() -> {
            pending--;
            busy.set(pending > 0);
            outcome.run();
        });
    }

    /** Waits for the queued tasks, a backup among them, before letting go. */
    @Override
    public void close() {
        thread.shutdown();
        try {
            if (!thread.awaitTermination(10, TimeUnit.MINUTES)) {
                LOG.warning("Worker did not finish");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
