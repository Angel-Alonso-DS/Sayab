package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.db.Database;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.sqlite.mc.SQLiteMCChacha20Config;

/** P3-02 to P3-06 and P3-09. */
class AccessTest extends AccessTestBase {

    @Test
    void p302FirstStartCreatesProfileKeyFilesAndDatabase() throws Exception {
        assertTrue(access.installed());
        assertEquals(USER, access.username().orElseThrow());
        assertArrayEquals(Files.readAllBytes(main()), Files.readAllBytes(copy()));
        assertEquals(List.of("Médica Prueba|CEDULA-PRUEBA-000|usuaria|"),
                rows("SELECT nombre, cedula_profesional, usuario FROM usuario"));
        assertEquals(List.of("acceso|"), actions());
        assertFalse(Files.exists(directory.resolve(Database.FILE_NAME + ".new")));
        assertTrue(code.matches("([0-9A-HJKMNP-TV-Z]{5}-){4}[0-9A-HJKMNP-TV-Z]{5}"));
        for (Path file : List.of(main(), directory.resolve(Database.FILE_NAME))) {
            assertFalse(TestData.contains(file, PASSWORD));
            assertFalse(TestData.contains(file, code));
            assertFalse(TestData.contains(file, code.replace("-", "")));
        }
        assertThrows(AccessException.NotAvailable.class,
                () -> access.prepareFirstStart(DOCTOR, USER, PASSWORD.toCharArray()));
    }

    @Test
    void p302ThePasswordIsNotTheDatabaseKey() {
        String url = "jdbc:sqlite:" + directory.resolve(Database.FILE_NAME);
        for (int iterations : new int[] {64_007, 600_000}) {
            assertThrows(SQLException.class, () -> SQLiteMCChacha20Config.getDefault()
                    .setKdfIter(iterations).withKey(PASSWORD).build().createConnection(url)
                    .close());
        }
    }

    @Test
    void p302NothingIsWrittenBeforeTheCodeIsConfirmed(
            @org.junit.jupiter.api.io.TempDir Path empty) throws Exception {
        Access other = new Access(empty, clock);
        other.prepareFirstStart(DOCTOR, USER, PASSWORD.toCharArray()).close();

        assertFalse(other.installed());
        assertTrue(other.username().isEmpty());
        try (var files = Files.list(empty)) {
            assertEquals(List.of(), files.toList());
        }
        assertThrows(AccessException.NotAvailable.class,
                () -> other.login(USER, PASSWORD.toCharArray()));
    }

    @Test
    void p303LoginAndTheSameMessageForWrongUserOrPassword() {
        try (Session session = login(PASSWORD)) {
            assertEquals(USER, session.username());
            assertEquals("Médica Prueba",
                    session.clinic().profile().doctor().orElseThrow().name());
        }
        access.login("  USUARIA ", PASSWORD.toCharArray()).close();

        String wrongPassword = assertThrows(AccessException.WrongCredentials.class,
                () -> login("frase equivocada")).getMessage();
        String wrongUser = assertThrows(AccessException.WrongCredentials.class,
                () -> access.login("otra", PASSWORD.toCharArray())).getMessage();
        assertEquals("Usuario o contraseña incorrectos.", wrongPassword);
        assertEquals(wrongPassword, wrongUser);
    }

    /** CA-01.4: unlocking the screen is an access; checking it for another operation is not. */
    @Test
    void p303UnlockingTheScreenIsLoggedAsAnAccess() throws Exception {
        try (Session session = login(PASSWORD)) {
            session.verifyPassword(PASSWORD.toCharArray());
            assertEquals(List.of("acceso|", "acceso|", "acceso|"), actions());

            session.prepareRecoveryCode(PASSWORD.toCharArray()).close();
            assertEquals(3, actions().size());
        }
    }

    @Test
    void p304RecoveryWithTheCodeAsTyped() throws Exception {
        String typed = " " + code.toLowerCase().replace("-", " ")
                .replace('1', 'l').replace('0', 'o') + " ";

        access.recover(typed.toCharArray(), NEW_PASSWORD.toCharArray()).close();

        assertThrows(AccessException.WrongCredentials.class, () -> login(PASSWORD));
        login(NEW_PASSWORD).close();
        List<String> actions = actions();
        assertEquals(List.of("acceso|", "acceso|", "recuperar_acceso|"),
                actions.subList(0, 3));
        // The code keeps working until it is regenerated.
        access.recover(code.toCharArray(), PASSWORD.toCharArray()).close();
    }

    @Test
    void p304IAndLAreReadAsOne() {
        assertArrayEquals("1111100000222223333344444".toCharArray(), RecoveryCode.normalize(
                "iIlL1-oO0o0-22222-33333-44444".toCharArray()));
        for (String wrong : new String[] {"", "11111", code + "1", code.substring(1) + "U"}) {
            assertEquals(null, RecoveryCode.normalize(wrong.toCharArray()), wrong);
        }
    }

    @Test
    void p304AWrongCodeOrAWeakNewPasswordChangeNothing() throws Exception {
        String other = new String(RecoveryCode.generate());
        assertThrows(AccessException.WrongRecoveryCode.class,
                () -> access.recover(other.toCharArray(), NEW_PASSWORD.toCharArray()));
        assertThrows(AccessException.WrongRecoveryCode.class,
                () -> access.recover("corto".toCharArray(), NEW_PASSWORD.toCharArray()));
        byte[] before = Files.readAllBytes(main());
        assertThrows(AccessException.NotAccepted.class,
                () -> access.recover(code.toCharArray(), "corta".toCharArray()));
        assertArrayEquals(before, Files.readAllBytes(main()));
        assertEquals(List.of("acceso|"), actions());
    }

    /** P3-05: the database is not encrypted again, the data key is only wrapped again. */
    @Test
    void p305ChangingThePasswordKeepsTheDatabaseKey() throws Exception {
        long generation = generation(main());
        try (Session session = login(PASSWORD)) {
            session.changePassword(PASSWORD.toCharArray(), NEW_PASSWORD.toCharArray());
            assertArrayEquals(databaseKey, session.databaseKey());
        }

        assertEquals(generation + 1, generation(main()));
        assertEquals(generation + 1, generation(copy()));
        assertThrows(AccessException.WrongCredentials.class, () -> login(PASSWORD));
        try (Session session = login(NEW_PASSWORD)) {
            assertArrayEquals(databaseKey, session.databaseKey());
        }
        Database.open(directory.resolve(Database.FILE_NAME), databaseKey).close();
        assertTrue(actions().contains("cambiar_contrasena|"));
    }

    @Test
    void p305TheCurrentPasswordIsRequired() throws Exception {
        byte[] before = Files.readAllBytes(main());
        try (Session session = login(PASSWORD)) {
            assertThrows(AccessException.WrongCredentials.class, () -> session.changePassword(
                    "frase equivocada".toCharArray(), NEW_PASSWORD.toCharArray()));
        }
        assertArrayEquals(before, Files.readAllBytes(main()));
    }

    @Test
    void p306RegeneratingTheCode() throws Exception {
        String renewed;
        try (Session session = login(PASSWORD)) {
            assertThrows(AccessException.WrongCredentials.class,
                    () -> session.prepareRecoveryCode("frase equivocada".toCharArray()));
            Session.NewCode pending = session.prepareRecoveryCode(PASSWORD.toCharArray());
            renewed = new String(pending.recoveryCode());
            // Not confirmed yet: nothing changed.
            assertFalse(actions().contains("regenerar_codigo|"));
            pending.commit();
        }

        assertFalse(renewed.equals(code));
        assertTrue(actions().contains("regenerar_codigo|"));
        assertThrows(AccessException.WrongRecoveryCode.class,
                () -> access.recover(code.toCharArray(), NEW_PASSWORD.toCharArray()));
        login(PASSWORD).close();
        access.recover(renewed.toCharArray(), NEW_PASSWORD.toCharArray()).close();
    }

    @Test
    void p309PasswordPolicy() {
        for (String refused : new String[] {
            "123456789", "Usuaria Larga", "  MEDICA PRUEBA ", "QWERTYUIOP", "Contrasena123"}) {
            assertThrows(AccessException.NotAccepted.class, () -> PasswordPolicy.check(
                    refused.toCharArray(), "usuaria larga", "Médica Prueba"), refused);
        }
        PasswordPolicy.check("abcde fghi".toCharArray(), "usuaria", "Médica Prueba");
        PasswordPolicy.check("ññññññññññ".toCharArray(), "usuaria", "Médica Prueba");
        // Ten characters, counted as code points.
        assertThrows(AccessException.NotAccepted.class, () -> PasswordPolicy.check(
                "\uD83D\uDE00".repeat(5).toCharArray(), "usuaria", "Médica Prueba"));
    }

    @Test
    void p309PolicyAppliesWhenChanging() {
        try (Session session = login(PASSWORD)) {
            assertThrows(AccessException.NotAccepted.class, () -> session.changePassword(
                    PASSWORD.toCharArray(), "Médica Prueba".toCharArray()));
        }
        login(PASSWORD).close();
    }

    @Test
    void composedAndDecomposedPasswordsAreTheSame() {
        try (Session session = login(PASSWORD)) {
            session.changePassword(PASSWORD.toCharArray(), "contrase\u00f1a larga".toCharArray());
        }
        login("contrasen\u0303a larga").close();
    }

    @Test
    void closedSessionsDoNothingAndKeysDiffer() {
        Session session = login(PASSWORD);
        byte[] documents = session.documentKey();
        byte[] backups = session.backupKey();
        assertFalse(Arrays.equals(documents, backups));
        assertFalse(Arrays.equals(documents, databaseKey));
        assertFalse(Arrays.equals(backups, databaseKey));
        session.close();
        assertThrows(IllegalStateException.class, session::clinic);
        assertThrows(IllegalStateException.class, session::documentKey);
    }
}
