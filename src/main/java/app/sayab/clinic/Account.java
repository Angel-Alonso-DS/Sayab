package app.sayab.clinic;

import java.time.Instant;
import java.util.List;

/**
 * What the access service writes in the database. The key file is written inside the same
 * transaction as the audit row: if writing it fails, the row is not kept.
 */
public final class Account {

    private final Store store;
    private final Profile profile;

    Account(Store store, Profile profile) {
        this.store = store;
        this.profile = profile;
    }

    /** The doctor's profile and the name to log in with, at the first start. */
    public void create(Profile.Doctor doctor, String username) {
        store.transaction(() -> {
            profile.createDoctor(doctor);
            return store.update("UPDATE usuario SET usuario = ?", username);
        });
    }

    /** A successful login, after the failed ones that happened while the database was closed. */
    public void access(List<Instant> failures) {
        store.transaction(() -> {
            for (Instant failure : failures) {
                store.audit("acceso_fallido", failure);
            }
            store.audit("acceso", store.instant());
            return null;
        });
    }

    /** A wrong password while the database is open. */
    public void failedAccess() {
        store.transaction(() -> {
            store.audit("acceso_fallido", store.instant());
            return null;
        });
    }

    public void passwordChanged(Runnable writeKeys) {
        logged("cambiar_contrasena", writeKeys);
    }

    public void codeRegenerated(Runnable writeKeys) {
        logged("regenerar_codigo", writeKeys);
    }

    /** A recovery with the code, which is also an access. */
    public void recovered(List<Instant> failures, Runnable writeKeys) {
        store.transaction(() -> {
            access(failures);
            logged("recuperar_acceso", writeKeys);
            return null;
        });
    }

    private void logged(String action, Runnable writeKeys) {
        store.transaction(() -> {
            store.audit(action, store.instant());
            writeKeys.run();
            return null;
        });
    }
}
