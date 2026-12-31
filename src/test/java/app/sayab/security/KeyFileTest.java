package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** P3-07: the key file. */
class KeyFileTest extends AccessTestBase {

    // Offsets for the username "usuaria".
    private static final int GENERATION = 10;
    private static final int USERNAME = 20;
    private static final int PASSWORD_ENVELOPE = 27;
    private static final int ENVELOPE_LENGTH = 1 + 4 + 16 + 12 + 48;
    private static final int RECOVERY_ENVELOPE = PASSWORD_ENVELOPE + ENVELOPE_LENGTH;

    /** Changes one byte; with a new checksum it looks intact until it is unlocked. */
    private static void alter(Path file, int position, boolean fixChecksum)
            throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        bytes[position] ^= 1;
        if (fixChecksum) {
            bytes = AtomicFile.withChecksum(Arrays.copyOf(bytes, bytes.length - 32));
        }
        Files.write(file, bytes);
    }

    @Test
    void p307TheDocumentedLayout() throws Exception {
        byte[] bytes = Files.readAllBytes(main());
        assertEquals("SAYABKEY", new String(bytes, 0, 8));
        assertEquals(1, ByteBuffer.wrap(bytes).getShort(8));
        assertEquals(1, generation(main()));
        assertEquals("usuaria", new String(bytes, USERNAME, 7));
        assertEquals(1, bytes[PASSWORD_ENVELOPE]);
        assertEquals(2, bytes[RECOVERY_ENVELOPE]);
        assertEquals(600_000, ByteBuffer.wrap(bytes).getInt(PASSWORD_ENVELOPE + 1));
        assertEquals(RECOVERY_ENVELOPE + ENVELOPE_LENGTH + 32 + 32, bytes.length);
    }

    @Test
    void p307ADamagedOrMissingCopyIsRepairedFromTheOther() throws Exception {
        byte[] intact = Files.readAllBytes(main());
        for (Path damaged : new Path[] {main(), copy()}) {
            alter(damaged, USERNAME, false);
            login(PASSWORD).close();
            assertArrayEquals(intact, Files.readAllBytes(damaged));

            Files.write(damaged, Arrays.copyOf(intact, 40));
            login(PASSWORD).close();
            assertArrayEquals(intact, Files.readAllBytes(damaged));

            Files.delete(damaged);
            login(PASSWORD).close();
            assertArrayEquals(intact, Files.readAllBytes(damaged));
        }
    }

    @Test
    void p307AnAlteredCopyWithAGoodChecksumIsDetected() throws Exception {
        byte[] intact = Files.readAllBytes(main());
        for (int position : new int[] {
            USERNAME, GENERATION + 7, PASSWORD_ENVELOPE + 40, RECOVERY_ENVELOPE + 40}) {
            alter(main(), position, true);
            login(PASSWORD).close();
            assertArrayEquals(intact, Files.readAllBytes(main()), "byte " + position);
        }
    }

    @Test
    void p307BothDamagedIsAClearError() throws Exception {
        alter(main(), USERNAME, false);
        alter(copy(), PASSWORD_ENVELOPE, false);

        AccessException.KeyFileDamaged error = assertThrows(
                AccessException.KeyFileDamaged.class, () -> login(PASSWORD));
        assertEquals("El archivo de claves está dañado. Restaure un respaldo.",
                error.getMessage());
        assertThrows(AccessException.KeyFileDamaged.class,
                () -> access.recover(code.toCharArray(), NEW_PASSWORD.toCharArray()));
    }

    @Test
    void p307BothAlteredWithGoodChecksumsAreDetected() throws Exception {
        for (Path file : new Path[] {main(), copy()}) {
            alter(file, RECOVERY_ENVELOPE + 40, true);
        }
        assertThrows(AccessException.KeyFileDamaged.class, () -> login(PASSWORD));
    }

    @Test
    void p307WeakenedIterationsAreRefused() throws Exception {
        for (Path file : new Path[] {main(), copy()}) {
            byte[] bytes = Files.readAllBytes(file);
            ByteBuffer.wrap(bytes).putInt(PASSWORD_ENVELOPE + 1, 1);
            Files.write(file, AtomicFile.withChecksum(
                    Arrays.copyOf(bytes, bytes.length - 32)));
        }
        assertThrows(AccessException.KeyFileDamaged.class, () -> login(PASSWORD));
    }

    @Test
    void p307AnInterruptedWriteLeavesThePreviousFile() throws Exception {
        byte[] before = Files.readAllBytes(main());
        // A directory in the way of the temporary file makes the write fail.
        Path obstacle = Files.createDirectory(directory.resolve("sayab.keys.tmp"));
        try (Session session = login(PASSWORD)) {
            assertThrows(AccessException.class, () -> session.changePassword(
                    PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray()));
        }

        assertArrayEquals(before, Files.readAllBytes(main()));
        assertArrayEquals(before, Files.readAllBytes(copy()));
        // Nor is the change logged.
        assertEquals(java.util.List.of("acceso|", "acceso|"), actions());
        Files.delete(obstacle);
        login(PASSWORD).close();
    }

    @Test
    void p307IfOnlyTheFirstCopyIsWrittenTheOldPasswordStaysOut() throws Exception {
        Path obstacle = Files.createDirectory(directory.resolve("sayab.keys.2.tmp"));
        try (Session session = login(PASSWORD)) {
            session.changePassword(PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray());
        }
        assertEquals(2, generation(main()));
        assertEquals(1, generation(copy()));
        Files.delete(obstacle);

        assertThrows(AccessException.WrongCredentials.class, () -> login(PASSWORD));
        assertEquals(1, generation(copy()), "a refused password repairs nothing");
        login(NEW_PASSWORD).close();
        assertArrayEquals(Files.readAllBytes(main()), Files.readAllBytes(copy()));
    }
}
