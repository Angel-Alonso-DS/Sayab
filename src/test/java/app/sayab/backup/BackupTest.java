package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.db.Database;
import app.sayab.security.TestKeys;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BackupTest {

    private static final List<String> QUERIES = List.of(
            "SELECT * FROM pacientes ORDER BY id", "SELECT * FROM citas ORDER BY id",
            "SELECT * FROM notas ORDER BY id", "SELECT * FROM documentos ORDER BY id",
            "SELECT * FROM usuario ORDER BY id");

    @TempDir
    Path directory;

    private Path data;
    private Path backup;
    private byte[] key;

    @BeforeEach
    void createBackup() throws Exception {
        data = Files.createDirectory(directory.resolve("data"));
        backup = directory.resolve("backups/copia.sayabbak");
        key = TestKeys.install(data, TestData.password());
        TestData.seeded(data, key).close();
        BackupService.create(data, backup, TestData.password());
    }

    @Test
    void p004BackupIsVerifiedAndLeavesNoWorkFiles() throws Exception {
        BackupService.verify(backup, TestData.password());
        try (Stream<Path> files = Files.list(backup.getParent())) {
            assertEquals(List.of(backup), files.toList());
        }
        assertThrows(BackupException.class,
                () -> BackupService.verify(backup, "otra-clave".toCharArray()));
        assertThrows(FileAlreadyExistsException.class,
                () -> BackupService.create(data, backup, TestData.password()));
    }

    @Test
    void p001BackupFileHasNoPlaintext() throws Exception {
        List<String> texts = List.of("Prueba 01", "555-000-0001", TestData.REASON_TEXT,
                TestData.DIAGNOSIS_TEXT, "%PDF-", "documento-prueba", BackupService.MANIFEST,
                "SQLite format", "SAYABKEY", new String(TestData.password()));
        for (String text : texts) {
            assertFalse(TestData.contains(backup, text), text);
        }
        // Control: the ZIP is stored uncompressed, so only encryption hides the PDF and names.
        Path plain = directory.resolve("plain.zip");
        Files.write(plain, BackupCrypto.decrypt(Files.readAllBytes(backup), TestData.password()));
        assertTrue(TestData.contains(plain, "%PDF-"));
        assertTrue(TestData.contains(plain, "documento-prueba"));
        assertTrue(TestData.contains(plain, BackupService.MANIFEST));
    }

    @Test
    void p004AlteringOneByteOfTheContentFailsVerification() throws Exception {
        byte[] original = Files.readAllBytes(backup);
        for (int position : new int[] {
            BackupCrypto.HEADER_LENGTH, original.length / 2, original.length - 1 }) {
            assertAlteredByteFails(original, position);
        }
    }

    @Test
    void p004AlteringAnyByteOfTheHeaderFailsVerification() throws Exception {
        byte[] original = Files.readAllBytes(backup);
        for (int position = 0; position < BackupCrypto.HEADER_LENGTH; position++) {
            assertAlteredByteFails(original, position);
        }
    }

    @Test
    void p004TruncatedBackupFailsVerification() throws Exception {
        byte[] original = Files.readAllBytes(backup);
        Files.write(backup, Arrays.copyOf(original, original.length - 1));
        assertThrows(BackupException.class,
                () -> BackupService.verify(backup, TestData.password()));
    }

    /** Decrypting by hand shows that the header is required as additional authenticated data. */
    @Test
    void headerIsAuthenticatedAsAdditionalData() throws Exception {
        byte[] file = Files.readAllBytes(backup);
        ByteBuffer header = ByteBuffer.wrap(file, 10, BackupCrypto.HEADER_LENGTH - 10);
        int iterations = header.getInt();
        byte[] salt = new byte[16];
        byte[] nonce = new byte[12];
        header.get(salt).get(nonce);
        assertEquals(600_000, iterations);

        assertDoesNotThrow(() -> decrypt(file, salt, nonce, iterations, true));
        assertThrows(AEADBadTagException.class,
                () -> decrypt(file, salt, nonce, iterations, false));
    }

    @Test
    void p004SaltAndNonceDifferBetweenBackups() throws Exception {
        Path second = directory.resolve("backups/segunda.sayabbak");
        BackupService.create(data, second, TestData.password());
        byte[] a = Files.readAllBytes(backup);
        byte[] b = Files.readAllBytes(second);
        assertFalse(Arrays.equals(a, 14, 30, b, 14, 30), "salt");
        assertFalse(Arrays.equals(a, 30, 42, b, 30, 42), "nonce");
    }

    @Test
    void p004FileNotMatchingTheManifestFailsVerification() throws Exception {
        byte[] zip = BackupCrypto.decrypt(Files.readAllBytes(backup), TestData.password());
        ByteArrayOutputStream altered = new ByteArrayOutputStream();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip));
                ZipOutputStream out = new ZipOutputStream(altered)) {
            for (ZipEntry entry = in.getNextEntry(); entry != null; entry = in.getNextEntry()) {
                byte[] content = in.readAllBytes();
                if (entry.getName().equals(TestData.DOCUMENT_PATH)) {
                    content[content.length - 1] ^= 1;
                }
                out.putNextEntry(new ZipEntry(entry.getName()));
                out.write(content);
            }
        }
        // Validly encrypted, so only the SHA-256 of the manifest can detect the change.
        Path forged = directory.resolve("forged.sayabbak");
        try (OutputStream out = BackupCrypto.encrypting(
                Files.newOutputStream(forged), TestData.password())) {
            out.write(altered.toByteArray());
        }
        BackupException error = assertThrows(BackupException.class,
                () -> BackupService.verify(forged, TestData.password()));
        assertEquals("A file does not match the manifest", error.getMessage());
    }

    @Test
    void p004RestoreIntoEmptyDirectoryReproducesDataAndDocuments() throws Exception {
        Path target = Files.createDirectory(directory.resolve("restored"));

        BackupService.restore(backup, target, TestData.password());

        assertArrayEquals(Files.readAllBytes(data.resolve(TestData.DOCUMENT_PATH)),
                Files.readAllBytes(target.resolve(TestData.DOCUMENT_PATH)));
        try (Database original = open(data); Database restored = open(target)) {
            for (String query : QUERIES) {
                assertEquals(TestData.rows(original.connection(), query),
                        TestData.rows(restored.connection(), query), query);
            }
        }
    }

    @Test
    void p004RestoreRejectsNonEmptyDirectoryWithoutTouchingIt() throws Exception {
        Path target = Files.createDirectory(directory.resolve("occupied"));
        Path existing = Files.writeString(target.resolve("existente.txt"), "intacto");

        assertThrows(BackupException.class,
                () -> BackupService.restore(backup, target, TestData.password()));

        try (Stream<Path> files = Files.list(target)) {
            assertEquals(List.of(existing), files.toList());
        }
        assertEquals("intacto", Files.readString(existing));
    }

    @Test
    void p004FailedRestoreLeavesNothingBehind() throws Exception {
        Path target = directory.resolve("restored");

        assertThrows(BackupException.class,
                () -> BackupService.restore(backup, target, "otra-clave".toCharArray()));

        assertFalse(Files.exists(target));
        try (Stream<Path> files = Files.list(directory)) {
            assertFalse(files.anyMatch(p -> p.getFileName().toString().startsWith(".sayab-")));
        }
    }

    @Test
    void aWrongPasswordOrAMissingKeyFileStopsTheBackup() throws Exception {
        Path second = directory.resolve("backups/segunda.sayabbak");
        assertThrows(BackupException.class,
                () -> BackupService.create(data, second, "otra-clave".toCharArray()));
        Files.delete(data.resolve("sayab.keys"));
        Files.deleteIfExists(data.resolve("sayab.keys.2"));
        assertThrows(BackupException.class,
                () -> BackupService.create(data, second, TestData.password()));
        assertFalse(Files.exists(second));
    }

    @Test
    void backupIsRefusedWhileTheDatabaseIsOpen() throws Exception {
        Path second = directory.resolve("backups/segunda.sayabbak");
        try (Database open = open(data)) {
            assertEquals(1, TestData.rows(open.connection(), "SELECT 1").size());
            assertThrows(BackupException.class,
                    () -> BackupService.create(data, second, TestData.password()));
        }
        assertFalse(Files.exists(second));
    }

    private void assertAlteredByteFails(byte[] original, int position) throws IOException {
        byte[] altered = original.clone();
        altered[position] ^= 1;
        Files.write(backup, altered);
        assertThrows(BackupException.class,
                () -> BackupService.verify(backup, TestData.password()), "byte " + position);
    }

    private Database open(Path directory) throws SQLException, IOException {
        return Database.open(directory.resolve(Database.FILE_NAME), key);
    }

    private static byte[] decrypt(byte[] file, byte[] salt, byte[] nonce, int iterations,
            boolean withHeader) throws GeneralSecurityException {
        byte[] key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(new PBEKeySpec(TestData.password(), salt, iterations, 256))
                .getEncoded();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(128, nonce));
        if (withHeader) {
            cipher.updateAAD(file, 0, BackupCrypto.HEADER_LENGTH);
        }
        return cipher.doFinal(file, BackupCrypto.HEADER_LENGTH,
                file.length - BackupCrypto.HEADER_LENGTH);
    }

}
