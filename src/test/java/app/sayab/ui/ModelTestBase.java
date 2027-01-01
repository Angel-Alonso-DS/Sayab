package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

import app.sayab.ThreadGuard;
import app.sayab.backup.DataFolders;
import app.sayab.ui.access.FirstStartModel;
import app.sayab.ui.access.FolderModel;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * The view models without a window. The test thread plays the interface thread: it runs what the
 * worker reports back, and any disk access on it throws (P6-07).
 */
abstract class ModelTestBase {

    static final String USER = "usuaria";
    static final String PASSWORD = "frase de prueba uno";
    static final String NEW_PASSWORD = "frase de prueba dos";

    @TempDir
    Path temporary;

    final TestClock clock = new TestClock();
    private final BlockingQueue<Runnable> interfaceQueue = new LinkedBlockingQueue<>();

    DataFolders folders;
    Path chosen;
    Worker worker;
    AppContext context;
    SessionController controller;
    String code;

    static DataFolders foldersAt(Path root, Path suggested) {
        DataFolders plain = DataFolders.resolve(
                java.util.Map.of("SAYAB_HOME", root.toString()), "Linux", root);
        return new DataFolders(plain.root(), plain.data(), plain.localBackups(), plain.tmp(),
                plain.logs(), plain.quarantine(), Optional.of(suggested));
    }

    @BeforeEach
    void prepare() {
        Thread interfaceThread = Thread.currentThread();
        ThreadGuard.forbid(() -> Thread.currentThread() == interfaceThread);
        chosen = temporary.resolve("Sayab Respaldos");
        folders = foldersAt(temporary.resolve("sayab"), chosen);
        restartApplication();
    }

    @AfterEach
    void release() {
        settle();
        worker.run(() -> {
            controller.abandon();
            return null;
        }, ignored -> { }, error -> { });
        settle();
        worker.close();
        ThreadGuard.allowAll();
    }

    /** A new start of the application over the same folders. */
    final void restartApplication() {
        worker = new Worker(interfaceQueue::add);
        context = new AppContext(worker, folders, clock);
        controller = new SessionController(context);
    }

    /** Runs what comes back from the worker until it has nothing left. */
    final void settle() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (worker.busy() || !interfaceQueue.isEmpty()) {
            try {
                Runnable next = interfaceQueue.poll(20, TimeUnit.MILLISECONDS);
                if (next != null) {
                    next.run();
                }
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            if (System.nanoTime() > deadline) {
                fail("The worker did not finish");
            }
        }
    }

    /** For preparing and checking data: runs on the worker, as everything with the disk. */
    final <T> T onWorker(Callable<T> task) {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        worker.run(task, result::set, failure::set);
        settle();
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    final void onWorkerDo(Runnable task) {
        onWorker(() -> {
            task.run();
            return null;
        });
    }

    /** Does the first start from scratch and chooses the backup folder. */
    final void install() {
        controller.start();
        settle();
        assertEquals(SessionController.State.FIRST_START, controller.state());
        FirstStartModel model = firstStartUpToCode();
        String[] groups = code.split("-");
        model.firstGroup.set(groups[model.askedGroups().get(0) - 1]);
        model.secondGroup.set(groups[model.askedGroups().get(1) - 1]);
        model.codeDone();
        settle();
        assertEquals(SessionController.State.FOLDER, controller.state());
        FolderModel folder = new FolderModel(context, controller);
        folder.confirm();
        settle();
        assertEquals(SessionController.State.OPEN, controller.state());
    }

    final FirstStartModel firstStartUpToCode() {
        FirstStartModel model = new FirstStartModel(context, controller, new Random(1));
        model.fromScratch();
        model.doctorName.set("Médica Prueba");
        model.licence.set("CEDULA-PRUEBA-000");
        model.doctorDone();
        model.username.set(USER);
        model.password.set(PASSWORD);
        model.repeat.set(PASSWORD);
        model.accountDone();
        settle();
        code = model.code.get();
        return model;
    }
}
