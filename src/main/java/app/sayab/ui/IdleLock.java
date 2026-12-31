package app.sayab.ui;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * When the screen has to lock. It goes by the clock, not by a count of seconds, so that after a
 * suspension of the computer it is already due.
 */
public final class IdleLock {

    public static final Duration LIMIT = Duration.ofMinutes(10);

    private final Clock clock;
    private Instant last;

    public IdleLock(Clock clock) {
        this.clock = clock;
        this.last = clock.instant();
    }

    public void reset() {
        last = clock.instant();
    }

    public boolean expired() {
        return Duration.between(last, clock.instant()).compareTo(LIMIT) >= 0;
    }
}
