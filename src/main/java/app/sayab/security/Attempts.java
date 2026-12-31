package app.sayab.security;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * {@code sayab.attempts}: failed attempts, without secrets, kept apart from the key file.
 * Format, big-endian:
 *
 * <pre>
 * "SAYABATT" (8) · version u16 = 1 · failures in a row u32 · last failure i64 (epoch ms)
 * count u32 · that many i64 (epoch ms): failures not yet in the audit log
 * SHA-256 of all the above (32)
 * </pre>
 *
 * <p>A damaged or missing file counts as no failures: the wait is a nuisance, not a barrier.
 */
final class Attempts {

    static final String NAME = "sayab.attempts";
    static final int FREE_ATTEMPTS = 5;
    static final Duration FIRST_WAIT = Duration.ofSeconds(30);
    static final Duration MAX_WAIT = Duration.ofMinutes(15);

    private static final byte[] MAGIC = "SAYABATT".getBytes(StandardCharsets.US_ASCII);
    private static final short VERSION = 1;

    private record State(int consecutive, Instant last, List<Instant> pending) {

        static final State NONE = new State(0, Instant.EPOCH, List.of());
    }

    private final Path file;
    private final Clock clock;

    Attempts(Path directory, Clock clock) {
        this.file = directory.resolve(NAME);
        this.clock = clock;
    }

    /** How long until the next attempt is evaluated; zero if it can be made now. */
    Duration remaining() throws IOException {
        State state = read();
        if (state.consecutive() < FREE_ATTEMPTS) {
            return Duration.ZERO;
        }
        Duration wait = delay(state.consecutive());
        Duration left = Duration.between(clock.instant(), state.last().plus(wait));
        if (left.isNegative()) {
            return Duration.ZERO;
        }
        // The clock may have been set back: never longer than the wait itself.
        return left.compareTo(wait) > 0 ? wait : left;
    }

    /** 30 s after the fifth failure, doubling with each one more, up to 15 minutes. */
    static Duration delay(int consecutive) {
        if (consecutive < FREE_ATTEMPTS) {
            return Duration.ZERO;
        }
        Duration delay = FIRST_WAIT.multipliedBy(
                1L << Math.min(consecutive - FREE_ATTEMPTS, 10));
        return delay.compareTo(MAX_WAIT) > 0 ? MAX_WAIT : delay;
    }

    void requireNoWait() throws IOException {
        Duration remaining = remaining();
        if (!remaining.isZero()) {
            throw new AccessException.Wait(remaining);
        }
    }

    /** A pending failure is one still to be written in the audit log. */
    void failed(boolean pending) throws IOException {
        State state = read();
        Instant now = clock.instant();
        List<Instant> list = new ArrayList<>(state.pending());
        if (pending) {
            list.add(now);
        }
        write(new State(state.consecutive() + 1, now, list));
    }

    List<Instant> pending() throws IOException {
        return read().pending();
    }

    void clear() throws IOException {
        Files.deleteIfExists(file);
    }

    private State read() throws IOException {
        if (!Files.isRegularFile(file)) {
            return State.NONE;
        }
        byte[] body = AtomicFile.body(Files.readAllBytes(file));
        if (body == null) {
            return State.NONE;
        }
        try {
            ByteBuffer buffer = ByteBuffer.wrap(body);
            byte[] magic = new byte[MAGIC.length];
            buffer.get(magic);
            if (!Arrays.equals(magic, MAGIC) || buffer.getShort() != VERSION) {
                return State.NONE;
            }
            int consecutive = buffer.getInt();
            Instant last = Instant.ofEpochMilli(buffer.getLong());
            int count = buffer.getInt();
            List<Instant> pending = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                pending.add(Instant.ofEpochMilli(buffer.getLong()));
            }
            return new State(consecutive, last, pending);
        } catch (BufferUnderflowException e) {
            return State.NONE;
        }
    }

    private void write(State state) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(
                MAGIC.length + 2 + 4 + 8 + 4 + 8 * state.pending().size());
        buffer.put(MAGIC).putShort(VERSION).putInt(state.consecutive())
                .putLong(state.last().toEpochMilli()).putInt(state.pending().size());
        state.pending().forEach(instant -> buffer.putLong(instant.toEpochMilli()));
        AtomicFile.write(file, AtomicFile.withChecksum(buffer.array()));
    }
}
