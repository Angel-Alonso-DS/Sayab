package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.clinic.ClinicException;
import app.sayab.clinic.DocumentLog;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P5-01 to P5-07. */
class DocumentsTest extends DocumentsTestBase {

    private long attach(byte[] content) throws Exception {
        return documents.attach(chosen(ORIGINAL, content), patient);
    }

    private String mime(long id) {
        return session.clinic().documentLog().find(id).mimeType();
    }

    private void refused(String name, byte[] content) throws Exception {
        Path source = chosen(name, content);
        assertThrows(DocumentException.class, () -> documents.attach(source, patient), name);
    }

    @Test
    void p501TheTypeIsToldByTheContent() throws Exception {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2};
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2};

        assertEquals("application/pdf", mime(attach(pdf(100))));
        assertEquals("image/jpeg", mime(documents.attach(chosen("foto", jpeg), patient)));
        assertEquals("image/png", mime(documents.attach(chosen("foto.pdf", png), patient)));
        assertEquals("application/pdf",
                mime(documents.attach(chosen("renombrado.png", pdf(100)), patient)));

        refused("texto.pdf", "solo texto".getBytes(StandardCharsets.UTF_8));
        refused("vacio.pdf", new byte[0]);
        refused("animado.png", "GIF89a......".getBytes(StandardCharsets.US_ASCII));
        refused("corto.png", Arrays.copyOf(png, 4));
        assertEquals(4, documents.list(patient, true).size());
    }

    @Test
    void p501FiftyMegabytesIsTheLimit() throws Exception {
        long id = attach(pdf(Documents.MAX_SIZE));
        assertEquals(Documents.MAX_SIZE, documents.read(id).bytes().length);

        refused("grande.pdf", pdf(Documents.MAX_SIZE + 1));

        assertEquals(1, files(folders.data().resolve("documents")).size());
    }

    @Test
    void p502OnlyCiphertextUnderARandomName() throws Exception {
        long id = attach(pdf(3000));
        Path file = stored(id);
        byte[] bytes = Files.readAllBytes(file);

        assertNothingInClear(folders.root());
        assertTrue(file.getFileName().toString().matches("[0-9a-f]{32}\\.sayabdoc"));
        assertEquals("SAYABDOC", new String(bytes, 0, 8, StandardCharsets.US_ASCII));
        assertEquals(1, ByteBuffer.wrap(bytes).getShort(8));
        assertEquals(1 << 20, ByteBuffer.wrap(bytes).getInt(10));
        assertEquals(file.getFileName().toString(),
                HexFormat.of().formatHex(bytes, 46, 62) + ".sayabdoc");
        assertEquals(1, bytes[62], "a single block, the last one");
        assertEquals(ORIGINAL, documents.read(id).name());
    }

    private void unreadable(long id, byte[] altered, String what) throws Exception {
        Files.write(stored(id), altered);
        assertThrows(DocumentException.class, () -> documents.read(id), what);
    }

    @Test
    void p503TheOriginalBytesOrNothing() throws Exception {
        byte[] content = pdf(2_500_000);
        long id = attach(content);
        byte[] original = Files.readAllBytes(stored(id));
        assertArrayEquals(content, documents.read(id).bytes());

        // Each part of the header, the first block and the end.
        for (int position : new int[] {0, 9, 13, 14, 46, 62, 63, 70, original.length / 2,
            original.length - 1}) {
            byte[] altered = original.clone();
            altered[position] ^= 1;
            unreadable(id, altered, "byte " + position);
        }
        int block = 5 + (1 << 20) + 16;
        unreadable(id, Arrays.copyOf(original, 62 + 2 * block), "without the last block");
        unreadable(id, Arrays.copyOf(original, original.length - 1), "one byte short");
        unreadable(id, Arrays.copyOf(original, original.length + 1), "one byte more");
        unreadable(id, Arrays.copyOf(original, 30), "only part of the header");

        Files.write(stored(id), original);
        assertArrayEquals(content, documents.read(id).bytes());
        Files.delete(stored(id));
        assertThrows(DocumentException.class, () -> documents.read(id));
    }

    @Test
    void p503TwoFilesExchangedAreDetected() throws Exception {
        long first = attach(pdf(500));
        long second = attach(pdf(500));
        byte[] one = Files.readAllBytes(stored(first));
        byte[] other = Files.readAllBytes(stored(second));

        unreadable(first, other, "the second in place of the first");
        unreadable(second, one, "the first in place of the second");
    }

    @Test
    void p504TheHashIsThatOfTheOriginalAndTheClosedNoteCoversIt() throws Exception {
        byte[] content = pdf(1_200_000);
        long note = draft(patient);
        long id = documents.attachToNote(chosen(ORIGINAL, content), patient, note);
        String expected = HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        assertEquals(expected, session.clinic().documentLog().find(id).hash());

        session.clinic().notes().close(note);
        assertTrue(session.clinic().notes().verify(note));

        // Only possible by removing the trigger first.
        sql("DROP TRIGGER trg_documentos_update");
        sql("UPDATE documentos SET hash_integridad = '" + "0".repeat(64) + "'");
        assertFalse(session.clinic().notes().verify(note));
        assertThrows(DocumentException.class, () -> documents.read(id));
    }

    @Test
    void p505LinkedOnlyToADraftOfTheSamePatient() throws Exception {
        Path source = chosen(ORIGINAL, pdf(100));
        long other = newPatient("Otra", "555-000-0002");
        long note = draft(patient);

        assertThrows(ClinicException.NotAllowed.class,
                () -> documents.attachToNote(source, other, note));
        documents.attachToNote(source, patient, note);
        session.clinic().notes().close(note);
        assertThrows(ClinicException.NotAllowed.class,
                () -> documents.attachToNote(source, patient, note));
        long addendum = session.clinic().notes().createAddendum(note);
        assertThrows(ClinicException.NotAllowed.class,
                () -> documents.attachToAddendum(source, other, addendum));
        documents.attachToAddendum(source, patient, addendum);
        session.clinic().notes().saveAddendum(addendum, "Aclaración ficticia");
        session.clinic().notes().closeAddendum(addendum);
        assertThrows(ClinicException.NotAllowed.class,
                () -> documents.attachToAddendum(source, patient, addendum));

        assertEquals(2, files(folders.data().resolve("documents")).size());
        assertTrue(session.clinic().notes().verify(note));
        assertTrue(session.clinic().notes().verifyAddendum(addendum));
    }

    @Test
    void p505WithdrawnFromAClosedNoteTheFileIsKept() throws Exception {
        long note = draft(patient);
        long id = documents.attachToNote(chosen(ORIGINAL, pdf(100)), patient, note);
        session.clinic().notes().close(note);

        assertThrows(ClinicException.MissingData.class, () -> documents.withdraw(id, "  "));
        documents.withdraw(id, "Adjuntado por error");

        assertTrue(documents.list(patient, false).isEmpty());
        DocumentLog.Entry entry = documents.list(patient, true).getFirst();
        assertNotNull(entry.withdrawnAt());
        assertEquals("Adjuntado por error", entry.withdrawalReason());
        assertTrue(Files.exists(stored(id)));
        assertEquals(100, documents.read(id).bytes().length);
        assertTrue(session.clinic().notes().verify(note));
        assertThrows(ClinicException.NotAllowed.class,
                () -> documents.withdraw(id, "Otra vez"));
        assertThrows(ClinicException.NotFound.class, () -> documents.withdraw(99, "x"));
        assertEquals(List.of("adjuntar_documento|documento|" + id + "|",
                "retirar_documento|documento|" + id + "|"),
                sql("SELECT accion, entidad, entidad_id FROM registro_actividad"
                        + " WHERE entidad = 'documento' ORDER BY id"));
    }

    @Test
    void p505AnArchivedPatientCanStillReceiveDocuments() throws Exception {
        Path source = chosen(ORIGINAL, pdf(100));
        long note = draft(patient);
        long closed = draft(patient);
        session.clinic().notes().close(closed);
        long addendum = session.clinic().notes().createAddendum(closed);
        session.clinic().patients().archive(patient, true);

        documents.attach(source, patient);
        documents.attachToNote(source, patient, note);
        documents.attachToAddendum(source, patient, addendum);

        assertEquals(3, documents.list(patient, false).size());
    }

    @Test
    void p506IfTheRowFailsNoFileIsLeft() throws Exception {
        Path source = chosen(ORIGINAL, pdf(100));

        assertThrows(ClinicException.class, () -> documents.attach(source, 99));

        assertEquals(List.of(), files(folders.data().resolve("documents")));
        assertEquals(List.of(), files(folders.quarantine()));
    }

    @Test
    void p506AfterACutTheFilesWithoutARowAreSetAsideAtLogin() throws Exception {
        long id = attach(pdf(100));
        Path linked = stored(id);
        Path folder = linked.getParent();
        // As a cut would leave them, and one that is not of Sayab.
        Files.writeString(folder.resolve("0".repeat(32) + ".sayabdoc"), "huérfano");
        Files.writeString(folder.resolve("1".repeat(32) + ".sayabdoc.part"), "a medias");
        Files.writeString(Files.createDirectory(folder.resolve("sub")).resolve("x"), "ajeno");
        // A former one with the same name is not overwritten.
        Files.createDirectories(folders.quarantine());
        Files.writeString(folders.quarantine().resolve("x"), "anterior");

        session.close();
        session = access.login(USER, PASSWORD.toCharArray());
        documents = Documents.open(session, folders);

        assertEquals(List.of(linked), files(folder));
        assertEquals(List.of("0".repeat(32) + ".sayabdoc",
                "1".repeat(32) + ".sayabdoc.part", "2-x", "x"),
                files(folders.quarantine()).stream()
                        .map(file -> file.getFileName().toString()).toList());
        assertEquals("anterior", Files.readString(folders.quarantine().resolve("x")));
        assertEquals("ajeno", Files.readString(folders.quarantine().resolve("2-x")));
        assertEquals(0, documents.quarantineOrphans());
        assertEquals(100, documents.read(id).bytes().length);
    }

    @Test
    void p507NothingInClearAfterAttachingReadingAndWithdrawing() throws Exception {
        long id = attach(pdf(2_000_000));
        assertNothingInClear(folders.root());
        documents.read(id);
        assertNothingInClear(folders.root());
        documents.withdraw(id, "Adjuntado por error");
        assertNothingInClear(folders.root());
    }
}
