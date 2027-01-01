package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.ThreadGuard;
import app.sayab.clinic.BackupLog;
import app.sayab.db.Database;
import app.sayab.security.OpenedKeys;
import app.sayab.ui.SessionController.State;
import app.sayab.ui.access.FirstStartModel;
import app.sayab.ui.access.FolderModel;
import app.sayab.ui.access.LoginModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** P6-01 to P6-07: first start, login, lock and closing. */
class AccessCycleTest extends ModelTestBase {

    @Test
    void p607DiskAccessOnTheInterfaceThreadThrows() {
        assertThrows(IllegalStateException.class, ThreadGuard::check);
        assertThrows(IllegalStateException.class, () -> context.access().installed());
    }

    @Test
    void p601WithoutInstallationComesTheFirstStartAndWithOneTheLogin() {
        controller.start();
        settle();
        assertEquals(State.FIRST_START, controller.state());

        restartApplication();
        install();
        controller.requestExit();
        settle();
        restartApplication();
        controller.start();
        settle();
        assertEquals(State.LOGIN, controller.state());
    }

    @Test
    void p601ARestorationCutShortIsRecoveredBeforeLookingAtTheData() throws IOException {
        // recoverInterrupted() also empties the temporary folder: its trace shows it ran.
        Files.createDirectories(folders.tmp());
        Path leftover = Files.writeString(folders.tmp().resolve("resto"), "x");

        controller.start();
        settle();

        assertEquals(State.FIRST_START, controller.state());
        assertFalse(Files.exists(leftover));
    }

    @Test
    void p602WithoutConfirmingTheCodeThereIsNoGoingOn() {
        FirstStartModel model = firstStartUpToCode();
        assertEquals(FirstStartModel.Step.CODE, model.step.get());

        model.firstGroup.set("XXXXX");
        model.secondGroup.set("XXXXX");
        model.codeDone();
        settle();

        assertEquals(FirstStartModel.Step.CODE, model.step.get());
        assertFalse(model.error.get().isEmpty());
        assertFalse(onWorker(() -> context.access().installed()));
    }

    @Test
    void p602TheFirstStartEndsWithASessionAndABackupFolder() {
        install();

        assertEquals(Optional.of(chosen.toString()), onWorker(
                () -> context.backups().folder().map(folder -> chosen.toString())));
        assertTrue(Files.isDirectory(chosen));
    }

    @Test
    void p602APoorPasswordIsExplainedWhileTyping() {
        FirstStartModel model = new FirstStartModel(context, controller, new java.util.Random(1));
        model.fromScratch();
        model.password.set("corta");
        assertTrue(model.passwordHint.get().contains("10"));
        model.password.set(PASSWORD);
        assertEquals("La contraseña cumple los requisitos.", model.passwordHint.get());
    }

    @Test
    void p603RestoringWithThePasswordEntersTheRestoredData() {
        restore(false);
    }

    @Test
    void p603RestoringWithTheCodeAsksForANewPasswordAndEnters() {
        restore(true);
    }

    private void restore(boolean withCode) {
        install();
        onWorker(() -> context.clinic().patients()
                .createIncomplete("Paciente Respaldada", "555-000-0001"));
        controller.requestExit();
        settle();

        // Another computer: the same backup folder, nothing installed.
        folders = foldersAt(temporary.resolve("otra"), chosen);
        restartApplication();
        controller.start();
        settle();
        FirstStartModel model = new FirstStartModel(context, controller, new java.util.Random(1));
        model.restoreBackup();
        settle();
        assertFalse(model.backups.isEmpty());
        model.withCode.set(withCode);
        model.secret.set(withCode ? code : PASSWORD);
        if (withCode) {
            model.password.set(NEW_PASSWORD);
            model.repeat.set(NEW_PASSWORD);
        }
        model.restore();
        settle();

        // The folder of the backup is recorded in the restored data and exists here.
        assertEquals(State.OPEN, controller.state(), model.error.get());
        assertEquals(1, onWorker(() -> context.clinic().patients().counts().total()));
    }

    @Test
    void p604TheLoginMessageIsGenericAndTheWaitCountsDown() {
        install();
        controller.requestLogout();
        settle();
        assertEquals(State.LOGIN, controller.state());
        LoginModel model = new LoginModel(context, controller);
        model.load();
        settle();
        assertEquals(USER, model.username.get());

        model.username.set("otra");
        model.password.set(PASSWORD);
        model.login();
        settle();
        String wrongUser = model.error.get();
        model.username.set(USER);
        model.password.set("no es la contraseña");
        model.login();
        settle();
        assertEquals(wrongUser, model.error.get());

        for (int i = 0; i < 8 && model.waiting.get().isEmpty(); i++) {
            model.login();
            settle();
        }
        String first = model.waiting.get();
        // While it lasts, only the wait is said.
        assertNull(model.error.get());
        assertFalse(first.isEmpty());
        clock.advance(Duration.ofSeconds(1));
        model.tick();
        assertFalse(first.equals(model.waiting.get()));
        clock.advance(Duration.ofHours(1));
        model.tick();
        assertEquals("", model.waiting.get());
    }

    @Test
    void p604AfterRecoveringANewCodeIsSuggested() {
        install();
        controller.requestLogout();
        settle();
        LoginModel model = new LoginModel(context, controller);
        model.load();
        settle();
        model.forgot();
        model.code.set(code);
        model.newPassword.set(NEW_PASSWORD);
        model.repeat.set(NEW_PASSWORD);
        model.recover();
        settle();

        assertEquals(State.OPEN, controller.state());
        assertTrue(controller.noticeProperty().get().contains("recuperación"));
    }

    @Test
    void p605ItLocksAfterTenMinutesByTheClock() {
        install();
        clock.advance(Duration.ofMinutes(9));
        controller.tick();
        assertEquals(State.OPEN, controller.state());
        controller.activity();
        clock.advance(Duration.ofMinutes(9));
        controller.tick();
        assertEquals(State.OPEN, controller.state());

        // As after a suspension: the first thing seen is the mouse, and it is already due.
        clock.advance(Duration.ofHours(2));
        controller.activity();
        assertEquals(State.LOCKED, controller.state());
        settle();
    }

    @Test
    void p605UnlockingAsksForThePasswordAndIsLogged() {
        install();
        controller.lock();
        controller.unlock("no es la contraseña".toCharArray());
        settle();
        assertEquals(State.LOCKED, controller.state());
        assertFalse(controller.unlockErrorProperty().get().isEmpty());

        clock.advance(Duration.ofMinutes(1));
        int before = accesses();
        controller.unlock(PASSWORD.toCharArray());
        settle();

        assertEquals(State.OPEN, controller.state());
        assertTrue(accesses() > before);
    }

    private int accesses() {
        return onWorker(() -> {
            try (OpenedKeys keys = context.session().keys();
                    Database database = Database.open(folders.data().resolve(Database.FILE_NAME),
                            keys.databaseKey())) {
                return app.sayab.TestData.rows(database.connection(),
                        "SELECT id FROM registro_actividad WHERE accion = 'acceso'").size();
            }
        });
    }

    @Test
    void p605TheFirstLockOfTheDayMakesABackupInTheBackground() {
        install();
        assertEquals(0, backups());

        controller.lock();
        settle();
        assertEquals(1, backups());
        assertFalse(controller.backingUpProperty().get());

        controller.unlock(PASSWORD.toCharArray());
        settle();
        controller.lock();
        settle();
        assertEquals(1, backups());
    }

    private long backups() {
        try (Stream<Path> files = Files.list(chosen)) {
            return files.filter(file -> file.toString().endsWith(".sayabbak")).count();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void p606ClosingBacksUpAndAsksBeforeDiscardingAForm() {
        install();
        controller.unsaved(() -> true);
        controller.requestExit();
        assertTrue(controller.discardQuestionProperty().get());
        controller.keepEditing();
        assertEquals(State.OPEN, controller.state());

        controller.requestExit();
        controller.discardAndClose();
        assertEquals(State.CLOSING, controller.state());
        settle();

        assertEquals(State.EXITED, controller.state());
        assertEquals(1, backups());
    }

    @Test
    void p606ADraftIsSavedByTheWorkerWithoutAsking() {
        install();
        AtomicInteger saved = new AtomicInteger();
        controller.unsaved(new Unsaved() {
            @Override
            public boolean dirty() {
                return true;
            }

            @Override
            public Optional<Runnable> draftSave() {
                return Optional.of(() -> {
                    ThreadGuard.check();
                    saved.incrementAndGet();
                });
            }
        });

        controller.requestLogout();
        assertFalse(controller.discardQuestionProperty().get());
        settle();

        assertEquals(1, saved.get());
        assertEquals(State.LOGIN, controller.state());
    }

    @Test
    void p606IfTheBackupFailsItWarnsAndStillLetsClose() throws IOException {
        install();
        Files.delete(chosen);
        Files.writeString(chosen, "not a folder");

        controller.requestExit();
        settle();
        assertEquals(State.CLOSING, controller.state());
        assertFalse(controller.closeProblemProperty().get().isEmpty());

        controller.cancelClose();
        assertEquals(State.OPEN, controller.state());
        controller.requestExit();
        settle();
        controller.closeAnyway();
        settle();
        assertEquals(State.EXITED, controller.state());
        assertNull(controller.noticeProperty().get());
    }

    @Test
    void aMissingBackupFolderIsAskedForOnEntering() throws IOException {
        install();
        controller.requestLogout();
        settle();
        try (Stream<Path> files = Files.walk(chosen)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(file -> {
                assertTrue(file.toFile().delete());
            });
        }
        LoginModel model = new LoginModel(context, controller);
        model.load();
        settle();
        model.password.set(PASSWORD);
        model.login();
        settle();

        assertEquals(State.FOLDER, controller.state());
        new FolderModel(context, controller).confirm();
        settle();
        assertEquals(State.OPEN, controller.state());
    }

    @Test
    void onlyOneInstanceHoldsTheDataFolder() {
        assertTrue(onWorker(() -> {
            InstanceLock first = InstanceLock.acquire(folders.root()).orElseThrow();
            boolean second = InstanceLock.acquire(folders.root()).isPresent();
            first.close();
            InstanceLock again = InstanceLock.acquire(folders.root()).orElseThrow();
            again.close();
            return !second;
        }));
    }

    @Test
    void closingLeavesAVerifiedBackupInTheFolder() {
        install();
        controller.requestLogout();
        settle();
        restartApplication();
        controller.start();
        settle();
        LoginModel model = new LoginModel(context, controller);
        model.load();
        settle();
        model.password.set(PASSWORD);
        model.login();
        settle();
        assertTrue(onWorker(() -> context.clinic().backups()
                .lastVerified(BackupLog.Destination.FOLDER).isPresent()));
    }
}
