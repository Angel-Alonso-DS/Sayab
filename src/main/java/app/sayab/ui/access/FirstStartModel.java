package app.sayab.ui.access;

import app.sayab.backup.Backups;
import app.sayab.backup.Restore;
import app.sayab.clinic.Profile;
import app.sayab.security.Access;
import app.sayab.security.Session;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.common.Formats;
import app.sayab.ui.SessionController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.random.RandomGenerator;
import java.util.stream.Stream;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

/** The first start (P-02): from scratch or restoring a backup. */
public final class FirstStartModel {

    public enum Step { CHOICE, DOCTOR, ACCOUNT, CODE, CONFIRM, RESTORE, MISSING }

    public final ObjectProperty<Step> step = new SimpleObjectProperty<>(Step.CHOICE);
    public final StringProperty error = new SimpleStringProperty();

    public final StringProperty doctorName = new SimpleStringProperty("");
    public final StringProperty licence = new SimpleStringProperty("");
    public final StringProperty username = new SimpleStringProperty("");
    public final StringProperty password = new SimpleStringProperty("");
    public final StringProperty repeat = new SimpleStringProperty("");
    /** What is wrong with the password as typed, or that it will do. */
    public final StringProperty passwordHint = new SimpleStringProperty("");

    /** The recovery code, only while it is being shown. */
    public final StringProperty code = new SimpleStringProperty("");
    public final StringProperty firstGroup = new SimpleStringProperty("");
    public final StringProperty secondGroup = new SimpleStringProperty("");

    public final ObservableList<Restore.Available> backups = FXCollections.observableArrayList();
    public final ObjectProperty<Path> backupFile = new SimpleObjectProperty<>();
    public final BooleanProperty withCode = new SimpleBooleanProperty();
    public final StringProperty secret = new SimpleStringProperty("");
    /** How far the copy of documents is while restoring; empty otherwise. */
    public final StringProperty progress = new SimpleStringProperty("");
    /** The documents that the backup being restored will not bring back. */
    public final ObservableList<Restore.Missing> missing = FXCollections.observableArrayList();
    /** Where the dialog of another file opens; looked up away from the interface thread. */
    public final ObjectProperty<Path> browseFrom = new SimpleObjectProperty<>();

    private final AppContext context;
    private final SessionController controller;
    private final RandomGenerator random;
    private Access.FirstStart prepared;
    private int[] asked = {0, 1};
    private boolean working;
    /** A verified restoration that waits for the list of missing documents to be read. */
    private Restore.Prepared pending;

    public FirstStartModel(AppContext context, SessionController controller,
            RandomGenerator random) {
        this.context = context;
        this.controller = controller;
        this.random = random;
        password.addListener((observed, old, now) -> explain());
        username.addListener((observed, old, now) -> explain());
    }

    private void explain() {
        if (password.get().isEmpty()) {
            passwordHint.set("Al menos 10 caracteres. Puede ser una frase.");
            return;
        }
        passwordHint.set(Access.passwordProblem(password.get().toCharArray(), username.get(),
                doctorName.get()).orElse("La contraseña cumple los requisitos."));
    }

    public void fromScratch() {
        error.set(null);
        explain();
        step.set(Step.DOCTOR);
    }

    public void doctorDone() {
        if (doctorName.get().isBlank() || licence.get().isBlank()) {
            List<String> missing = new ArrayList<>();
            if (doctorName.get().isBlank()) {
                missing.add("nombre completo");
            }
            if (licence.get().isBlank()) {
                missing.add("cédula profesional");
            }
            error.set("Falta: " + String.join(", ", missing) + ".");
            return;
        }
        error.set(null);
        step.set(Step.ACCOUNT);
    }

    /** Prepares the installation and its code; nothing is written yet. */
    public void accountDone() {
        if (working) {
            return;
        }
        if (!password.get().equals(repeat.get())) {
            error.set("Las dos contraseñas no coinciden.");
            return;
        }
        error.set(null);
        working = true;
        Profile.Doctor doctor =
                new Profile.Doctor(doctorName.get().strip(), licence.get().strip());
        String name = username.get();
        char[] secretPassword = password.get().toCharArray();
        // What was prepared before going back keeps its code: it may be written down already.
        Access.FirstStart former = prepared;
        context.worker().run(() -> {
            try {
                return context.access().prepareFirstStart(doctor, name, secretPassword, former);
            } finally {
                Arrays.fill(secretPassword, '\0');
            }
        }, start -> {
            working = false;
            if (former != null) {
                former.close();
            }
            prepared = start;
            code.set(new String(start.recoveryCode()));
            int first = random.nextInt(groups());
            int second = (first + 1 + random.nextInt(groups() - 1)) % groups();
            asked = new int[] {Math.min(first, second), Math.max(first, second)};
            firstGroup.set("");
            secondGroup.set("");
            step.set(Step.CODE);
        }, this::fail);
    }

    private int groups() {
        return code.get().split("-").length;
    }

    /** The positions, from 1, of the two groups that have to be typed. */
    public List<Integer> askedGroups() {
        return List.of(asked[0] + 1, asked[1] + 1);
    }

    /** The code is out of sight from here on, unless gone back to. */
    public void codeNoted() {
        if (prepared != null) {
            error.set(null);
            firstGroup.set("");
            secondGroup.set("");
            step.set(Step.CONFIRM);
        }
    }

    /** Without the two groups there is no going on. */
    public void codeDone() {
        if (working || prepared == null) {
            return;
        }
        String[] parts = code.get().split("-");
        if (!typed(firstGroup).equals(parts[asked[0]])
                || !typed(secondGroup).equals(parts[asked[1]])) {
            error.set("Los grupos no coinciden con el código. Revíselo en su copia.");
            return;
        }
        error.set(null);
        working = true;
        Access.FirstStart start = prepared;
        context.worker().run(() -> controller.enter(start.commit()), needsFolder -> {
            forget();
            controller.entered(needsFolder);
        }, this::fail);
    }

    private static String typed(StringProperty group) {
        return group.get().strip().toUpperCase(Locale.ROOT);
    }

    public void back() {
        Step now = step.get();
        // A restoration under way would go on, and replace the data, after leaving its screen.
        if (working && now == Step.RESTORE) {
            return;
        }
        error.set(null);
        if (now == Step.CONFIRM) {
            step.set(Step.CODE);
        } else if (now == Step.CODE) {
            // Out of sight, and kept: going on again shows the same one.
            code.set("");
            step.set(Step.ACCOUNT);
        } else if (now == Step.ACCOUNT) {
            step.set(Step.DOCTOR);
        } else {
            step.set(Step.CHOICE);
        }
    }

    private void forget() {
        if (prepared != null) {
            prepared.close();
            prepared = null;
        }
        code.set("");
    }

    /** Proposes the newest backup of the folder of OneDrive, if there is one. */
    public void restoreBackup() {
        error.set(null);
        secret.set("");
        step.set(Step.RESTORE);
        Optional<Path> suggested = context.folders().suggestedBackupFolder();
        context.worker().run(
                () -> browseStart(suggested, Path.of(System.getProperty("user.home"))),
                browseFrom::set, failure -> { });
        suggested.ifPresent(folder -> context.worker().run(
                () -> Restore.available(folder), found -> {
                    backups.setAll(found);
                    if (backupFile.get() == null && !found.isEmpty()) {
                        backupFile.set(found.getFirst().file());
                    }
                }, this::fail));
    }

    /**
     * The folder of backups, which is in that of OneDrive; if it is not there, that of OneDrive;
     * and if neither, the personal one. The folder chosen in a former installation is written
     * inside its database, which cannot be read before restoring it.
     */
    static Path browseStart(Optional<Path> suggested, Path home) {
        return suggested
                .flatMap(folder -> Stream.of(folder, folder.getParent())
                        .filter(one -> one != null && Files.isDirectory(one))
                        .findFirst())
                .orElse(home);
    }

    /** With the recovery code, a new password has to be set to get in. */
    public void restore() {
        if (working) {
            return;
        }
        Path file = backupFile.get();
        if (file == null || secret.get().isBlank()) {
            String secretWanted = "su contraseña o el código de recuperación.";
            error.set(file != null ? "Escriba " + secretWanted
                    : secret.get().isBlank() ? "Elija un respaldo y escriba " + secretWanted
                    : "Elija un respaldo.");
            return;
        }
        boolean byCode = withCode.get();
        if (byCode) {
            if (!password.get().equals(repeat.get())) {
                error.set("Las dos contraseñas no coinciden.");
                return;
            }
            var problem = Access.passwordProblem(password.get().toCharArray(), "", "");
            if (problem.isPresent()) {
                error.set(problem.get());
                return;
            }
        }
        error.set(null);
        working = true;
        char[] typed = secret.get().toCharArray();
        context.worker().run(() -> {
            try {
                Restore restore = new Restore(context.folders(), context.clock());
                Backups.Progress copied = (done, total) -> context.worker().onInterface(
                        () -> progress.set("Copiando documentos: " + Formats.number(done)
                                + " de " + Formats.number(total)));
                return byCode ? restore.withRecoveryCode(file, typed, copied)
                        : restore.withPassword(file, typed, copied);
            } finally {
                Arrays.fill(typed, '\0');
            }
        }, verified -> {
            working = false;
            progress.set("");
            pending = verified;
            missing.setAll(verified.missing());
            if (missing.isEmpty()) {
                finishRestore();
            } else {
                step.set(Step.MISSING);
            }
        }, failure -> {
            progress.set("");
            fail(failure);
        });
    }

    /** Replaces the data with what was verified, and gets in. */
    public void finishRestore() {
        if (working || pending == null) {
            return;
        }
        Restore.Prepared verified = pending;
        boolean byCode = withCode.get();
        error.set(null);
        working = true;
        char[] typed = secret.get().toCharArray();
        char[] newPassword = password.get().toCharArray();
        boolean[] committed = {false};
        context.worker().run(() -> {
            try (verified) {
                verified.commit();
                committed[0] = true;
                Session session = byCode
                        ? context.access().recover(typed, newPassword)
                        : context.access().login(
                                context.access().username().orElseThrow(), typed);
                return controller.enter(session);
            } finally {
                Arrays.fill(typed, '\0');
                Arrays.fill(newPassword, '\0');
            }
        }, needsFolder -> {
            pending = null;
            forget();
            controller.entered(needsFolder);
        }, failure -> {
            pending = null;
            fail(failure);
            if (committed[0]) {
                controller.toLogin("El respaldo se restauró. " + Messages.of(failure));
            } else {
                step.set(Step.RESTORE);
            }
        });
    }

    /** Leaves the data as they were. */
    public void cancelRestore() {
        if (working || pending == null) {
            return;
        }
        Restore.Prepared discarded = pending;
        pending = null;
        context.worker().run(() -> {
            discarded.close();
            return null;
        }, ignored -> step.set(Step.RESTORE), this::fail);
    }

    private void fail(Throwable failure) {
        working = false;
        error.set(Messages.of(failure));
    }
}
