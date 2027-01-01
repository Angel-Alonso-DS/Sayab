package app.sayab.ui.access;

import app.sayab.security.Access;
import app.sayab.ui.AppContext;
import app.sayab.ui.Messages;
import app.sayab.ui.SessionController;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/** Login (P-01) and recovery with the code (RQ-33). */
public final class LoginModel {

    static final String NEW_CODE_HINT = "Entró con el código de recuperación. Conviene generar"
            + " uno nuevo; la opción llegará en «Perfil».";

    public final StringProperty username = new SimpleStringProperty("");
    public final StringProperty password = new SimpleStringProperty("");
    public final StringProperty error = new SimpleStringProperty();
    /** How long until another attempt is looked at; empty when there is no wait. */
    public final StringProperty waiting = new SimpleStringProperty("");
    public final BooleanProperty recovering = new SimpleBooleanProperty();
    public final StringProperty code = new SimpleStringProperty("");
    public final StringProperty newPassword = new SimpleStringProperty("");
    public final StringProperty repeat = new SimpleStringProperty("");
    public final BooleanProperty working = new SimpleBooleanProperty();

    private final AppContext context;
    private final SessionController controller;
    private Instant waitUntil;

    public LoginModel(AppContext context, SessionController controller) {
        this.context = context;
        this.controller = controller;
    }

    public void load() {
        context.worker().run(() -> context.access().username().orElse(""), username::set,
                failure -> error.set(Messages.of(failure)));
        askWait();
    }

    private void askWait() {
        context.worker().run(() -> context.access().retryAfter(), remaining -> {
            waitUntil = context.clock().instant().plus(remaining);
            tick();
        }, failure -> error.set(Messages.of(failure)));
    }

    /** Called every second to count the wait down. */
    public void tick() {
        Duration left = waitUntil == null ? Duration.ZERO
                : Duration.between(context.clock().instant(), waitUntil);
        if (left.isPositive()) {
            long seconds = left.plusMillis(999).toSeconds();
            // Only the wait is said while it lasts.
            error.set(null);
            waiting.set("Demasiados intentos. Espere " + seconds + " s.");
        } else {
            waiting.set("");
        }
    }

    public void login() {
        if (working.get() || !waiting.get().isEmpty()) {
            return;
        }
        working.set(true);
        error.set(null);
        String name = username.get();
        char[] typed = password.get().toCharArray();
        context.worker().run(() -> {
            try {
                return controller.enter(context.access().login(name, typed));
            } finally {
                Arrays.fill(typed, '\0');
            }
        }, needsFolder -> {
            working.set(false);
            password.set("");
            controller.entered(needsFolder);
        }, this::fail);
    }

    public void forgot() {
        error.set(null);
        recovering.set(true);
    }

    public void back() {
        error.set(null);
        code.set("");
        newPassword.set("");
        repeat.set("");
        recovering.set(false);
    }

    public void recover() {
        if (working.get() || !waiting.get().isEmpty()) {
            return;
        }
        if (!newPassword.get().equals(repeat.get())) {
            error.set("Las dos contraseñas no coinciden.");
            return;
        }
        var problem = Access.passwordProblem(newPassword.get().toCharArray(), username.get(), "");
        if (problem.isPresent()) {
            error.set(problem.get());
            return;
        }
        working.set(true);
        error.set(null);
        char[] typed = code.get().toCharArray();
        char[] replacement = newPassword.get().toCharArray();
        context.worker().run(() -> {
            try {
                return controller.enter(context.access().recover(typed, replacement));
            } finally {
                Arrays.fill(typed, '\0');
                Arrays.fill(replacement, '\0');
            }
        }, needsFolder -> {
            working.set(false);
            back();
            controller.noticeProperty().set(NEW_CODE_HINT);
            controller.entered(needsFolder);
        }, this::fail);
    }

    private void fail(Throwable failure) {
        working.set(false);
        error.set(Messages.of(failure));
        askWait();
    }
}
