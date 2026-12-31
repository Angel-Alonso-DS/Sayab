package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P3-08: failed attempts. */
class AttemptsTest extends AccessTestBase {

    private void failLogin() {
        assertThrows(AccessException.WrongCredentials.class,
                () -> login("frase equivocada"));
    }

    private Duration waiting() {
        return assertThrows(AccessException.Wait.class, () -> login(PASSWORD)).remaining();
    }

    @Test
    void p308TheWaitStartsAfterFiveFailuresGrowsAndSurvivesARestart() throws Exception {
        for (int i = 0; i < 4; i++) {
            failLogin();
            assertEquals(Duration.ZERO, access.retryAfter());
        }
        failLogin();
        assertEquals(Duration.ofSeconds(30), waiting());

        access = new Access(directory, clock);
        clock.advance(Duration.ofSeconds(29));
        assertEquals(Duration.ofSeconds(1), waiting());
        // Nor with the recovery code.
        assertThrows(AccessException.Wait.class,
                () -> access.recover(code.toCharArray(), NEW_PASSWORD.toCharArray()));
        clock.advance(Duration.ofSeconds(1));
        failLogin();
        assertEquals(Duration.ofMinutes(1), waiting());
        clock.advance(Duration.ofMinutes(1));

        login(PASSWORD).close();

        // Six failures, each with its date, and the access. The attempts refused during the
        // wait are not counted.
        assertEquals(List.of(
                "acceso|2026-03-11 16:00:00|",
                "acceso_fallido|2026-03-11 16:00:00|", "acceso_fallido|2026-03-11 16:00:00|",
                "acceso_fallido|2026-03-11 16:00:00|", "acceso_fallido|2026-03-11 16:00:00|",
                "acceso_fallido|2026-03-11 16:00:00|", "acceso_fallido|2026-03-11 16:00:30|",
                "acceso|2026-03-11 16:01:30|"),
                rows("SELECT accion, fecha FROM registro_actividad ORDER BY id"));
        assertFalse(Files.exists(directory.resolve(Attempts.NAME)));
        failLogin();
        assertEquals(Duration.ZERO, access.retryAfter());
    }

    @Test
    void p308TheWaitDoublesUpToFifteenMinutes() {
        assertEquals(Duration.ZERO, Attempts.delay(4));
        long[] seconds = {30, 60, 120, 240, 480, 900, 900};
        for (int i = 0; i < seconds.length; i++) {
            assertEquals(Duration.ofSeconds(seconds[i]), Attempts.delay(5 + i));
        }
        assertEquals(Duration.ofMinutes(15), Attempts.delay(10_000));
    }

    @Test
    void p308SettingTheClockBackDoesNotLengthenTheWait() {
        for (int i = 0; i < 5; i++) {
            failLogin();
        }
        clock.advance(Duration.ofDays(-2));
        assertEquals(Duration.ofSeconds(30), access.retryAfter());
    }

    @Test
    void p308LockScreenFailuresAreLoggedAtOnceAndCount() throws Exception {
        try (Session session = login(PASSWORD)) {
            session.verifyPassword(PASSWORD.toCharArray());
            for (int i = 0; i < 5; i++) {
                assertThrows(AccessException.WrongCredentials.class,
                        () -> session.verifyPassword("frase equivocada".toCharArray()));
                assertEquals(i + 4, actions().size());
            }
            assertThrows(AccessException.Wait.class,
                    () -> session.verifyPassword(PASSWORD.toCharArray()));
            clock.advance(Duration.ofSeconds(30));
            session.verifyPassword(PASSWORD.toCharArray());
        }
        // The failures are already logged: the next login adds only the access.
        login(PASSWORD).close();
        assertEquals(5, actions().stream().filter("acceso_fallido|"::equals).count());
        assertEquals(10, actions().size());
    }

    @Test
    void p308ADamagedFileCountsAsNoFailures() throws Exception {
        for (int i = 0; i < 5; i++) {
            failLogin();
        }
        Files.writeString(directory.resolve(Attempts.NAME), "dañado");
        login(PASSWORD).close();
    }
}
