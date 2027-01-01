package app.sayab.ui;

import java.util.Optional;

/** Something on screen that closing would lose. */
public interface Unsaved {

    boolean dirty();

    /**
     * For what is a draft, what the worker has to run to keep it; it must not read the screen.
     * Forms are not drafts: closing asks before discarding them.
     */
    default Optional<Runnable> draftSave() {
        return Optional.empty();
    }
}
