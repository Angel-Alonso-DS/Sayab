package app.sayab.ui;

import app.sayab.TestData;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that the test moves. It starts on a Wednesday at 9:00, local time UTC-6. */
final class TestClock extends Clock {

    private static final ZoneOffset ZONE = ZoneOffset.ofHours(-6);

    private Instant now = TestData.TODAY.atTime(LocalTime.of(9, 0)).toInstant(ZONE);

    synchronized void advance(Duration duration) {
        now = now.plus(duration);
    }

    @Override
    public synchronized Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return ZONE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }
}
