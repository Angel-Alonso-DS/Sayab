package app.sayab;

import java.util.function.BooleanSupplier;

/**
 * Keeps the database and the disk off the thread of the interface. The layers call
 * {@link #check()} where they start to work; the interface says which thread it must not be.
 */
public final class ThreadGuard {

    private static volatile BooleanSupplier forbidden = () -> false;

    private ThreadGuard() {
    }

    public static void forbid(BooleanSupplier onForbiddenThread) {
        forbidden = onForbiddenThread;
    }

    public static void allowAll() {
        forbidden = () -> false;
    }

    public static void check() {
        if (forbidden.getAsBoolean()) {
            throw new IllegalStateException("Disk access on the interface thread");
        }
    }
}
