package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import app.sayab.backup.Backups;
import app.sayab.documents.Documents;
import app.sayab.ui.SessionController.State;
import app.sayab.ui.access.FirstStartModel;
import app.sayab.ui.home.HomeModel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What the interface does with the documents copied beside the backups (D-054). */
class DocumentRestoreTest extends ModelTestBase {

    private void installWithADocument() throws IOException {
        install();
        Path file = Files.write(temporary.resolve("estudio-ficticio.pdf"),
                "%PDF-1.7 ficticio".getBytes(StandardCharsets.US_ASCII));
        onWorker(() -> {
            long patient = context.clinic().patients()
                    .createIncomplete("Paciente Respaldada", "555-000-0001").id();
            return Documents.open(context.session(), folders).attach(file, patient);
        });
    }

    private static void removeAll(Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                Files.delete(file);
            }
        }
    }

    @Test
    void theMissingDocumentsAreListedBeforeAnythingIsReplaced() throws Exception {
        installWithADocument();
        controller.requestExit();
        settle();
        assertEquals(State.EXITED, controller.state(), controller.closeProblemProperty().get());
        removeAll(chosen.resolve("documentos"));

        folders = foldersAt(temporary.resolve("otra"), chosen);
        restartApplication();
        controller.start();
        settle();
        FirstStartModel model = new FirstStartModel(context, controller, new java.util.Random(1));
        model.restoreBackup();
        settle();
        model.secret.set(PASSWORD);
        model.restore();
        // While it works, its screen cannot be left.
        model.back();
        assertEquals(FirstStartModel.Step.RESTORE, model.step.get());
        settle();

        assertEquals(FirstStartModel.Step.MISSING, model.step.get(), model.error.get());
        assertEquals(List.of("estudio-ficticio.pdf"),
                model.missing.stream().map(one -> one.document()).toList());
        assertFalse(Files.exists(folders.data()));

        model.cancelRestore();
        settle();
        assertEquals(FirstStartModel.Step.RESTORE, model.step.get());
        assertFalse(Files.exists(folders.data()));

        model.restore();
        settle();
        model.finishRestore();
        settle();

        assertEquals(State.OPEN, controller.state(), model.error.get());
        HomeModel home = new HomeModel(context);
        home.load();
        settle();
        assertEquals(List.of("Documentos faltantes o dañados: 1."), List.copyOf(home.notices));
    }

    @Test
    void enteringStartsTheWeeklyCheckAndHomeSaysAnIncompleteBackup() throws Exception {
        installWithADocument();
        controller.requestLogout();
        settle();
        var login = new app.sayab.ui.access.LoginModel(context, controller);
        login.load();
        settle();
        login.password.set(PASSWORD);
        login.login();
        settle();
        // The check runs on its own thread; closing the session waits for it or stops it.
        assertEquals(State.OPEN, controller.state());

        Path copy;
        try (Stream<Path> files = Files.list(chosen.resolve("documentos"))) {
            copy = files.findFirst().orElse(null);
        }
        if (copy == null) {
            onWorker(() -> context.backups().create(app.sayab.clinic.BackupLog.Kind.MANUAL));
            try (Stream<Path> files = Files.list(chosen.resolve("documentos"))) {
                copy = files.findFirst().orElseThrow();
            }
        }
        Files.writeString(copy, "otra cosa");
        clock.advance(java.time.Duration.ofMinutes(1));
        Backups.Result result =
                onWorker(() -> context.backups().create(app.sayab.clinic.BackupLog.Kind.MANUAL));

        assertEquals(Optional.of("En la carpeta de respaldo hay 1 documento que no coincide con"
                + " el de esta computadora."), SessionController.problem(result));
        HomeModel home = new HomeModel(context);
        home.load();
        settle();
        assertEquals(List.of("El último respaldo en la carpeta elegida quedó incompleto."),
                List.copyOf(home.notices));
    }

    @Test
    void theNoticesOfABackup() {
        Optional<Path> file = Optional.of(Path.of("x"));
        assertEquals(Optional.of("La carpeta de respaldo no tiene espacio. Quedó una copia en"
                + " esta computadora."), SessionController.problem(
                new Backups.Result(Optional.empty(), file, true, 1, 0, 0, true)));
        assertEquals(Optional.of("El respaldo se guardó, pero 2 documentos faltan o están"
                + " dañados. En la carpeta de respaldo hay 2 documentos que no coinciden con los"
                + " de esta computadora."), SessionController.problem(
                new Backups.Result(file, file, false, 1, 2, 2, false)));
        assertEquals(Optional.empty(), SessionController.problem(
                new Backups.Result(file, file, false, 1, 0, 0, false)));
    }
}
