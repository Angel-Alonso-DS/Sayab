package app.sayab.backup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P4-02: the format, on a backup of several blocks. */
class TamperingTest extends BackupTestBase {

    private Path backup;
    private byte[] original;
    private byte[] header;
    private final List<byte[]> blocks = new ArrayList<>();

    @BeforeEach
    void createBackup() throws Exception {
        // A database big enough for several blocks.
        try (var keys = session.keys();
                var database = app.sayab.db.Database.open(
                        folders.data().resolve(app.sayab.db.Database.FILE_NAME),
                        keys.databaseKey());
                var statement = database.connection().createStatement()) {
            statement.execute("CREATE TABLE relleno (x BLOB)");
            statement.execute("INSERT INTO relleno VALUES (randomblob(2200000))");
        }
        backup = newest();
        original = Files.readAllBytes(backup);
        int keysLength = ByteBuffer.wrap(original).getInt(56);
        header = Arrays.copyOf(original, 60 + keysLength);
        for (int at = header.length; at < original.length; ) {
            int length = 5 + ByteBuffer.wrap(original).getInt(at + 1);
            blocks.add(Arrays.copyOfRange(original, at, at + length));
            at += length;
        }
    }

    private void refused(byte[] altered, String what) throws IOException {
        Files.write(backup, altered);
        Restore restore = new Restore(foldersAt(temporary.resolve("destino")), clock);
        assertThrows(BackupException.class,
                () -> restore.withPassword(backup, PASSWORD.toCharArray()), what);
        assertEquals(List.of(), names(temporary.resolve("destino/tmp")), what);
    }

    private byte[] assemble(List<byte[]> parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes(header);
        parts.forEach(out::writeBytes);
        return out.toByteArray();
    }

    private void refusedWithByteChanged(int position) throws IOException {
        byte[] altered = original.clone();
        altered[position] ^= 1;
        refused(altered, "byte " + position);
    }

    @Test
    void p402TheDocumentedLayout() {
        assertEquals("SAYABBAK", new String(original, 0, 8));
        assertEquals(3, ByteBuffer.wrap(original).getShort(8));
        assertEquals(clock.instant().toEpochMilli(), ByteBuffer.wrap(original).getLong(10));
        assertEquals(6, ByteBuffer.wrap(original).getShort(18));
        assertEquals(1 << 20, ByteBuffer.wrap(original).getInt(20));
        assertEquals("SAYABKEY", new String(original, 60, 8));
        assertEquals(3, blocks.size());
        assertEquals(List.of((byte) 0, (byte) 0, (byte) 1),
                blocks.stream().map(block -> block[0]).toList());
    }

    @Test
    void p402AlteringTheHeaderTheKeyFileCopyOrABlock() throws Exception {
        // Date, schema version, block size, salt and length of the key file.
        for (int position : new int[] {0, 9, 17, 19, 23, 24, 55, 59}) {
            refusedWithByteChanged(position);
        }
        for (int position = 60; position < header.length; position += 37) {
            refusedWithByteChanged(position);
        }
        for (int position : new int[] {
            header.length, header.length + 4, header.length + 100, original.length / 2,
            original.length - 1}) {
            refusedWithByteChanged(position);
        }
    }

    @Test
    void p402TruncationReorderingDuplicationAndAdditions() throws Exception {
        byte[] first = blocks.get(0);
        byte[] second = blocks.get(1);
        byte[] last = blocks.get(2);
        refused(assemble(List.of(first, second)), "without the last block");
        refused(assemble(List.of(first)), "only one block");
        refused(header, "no blocks");
        refused(Arrays.copyOf(original, original.length - 1), "one byte short");
        refused(assemble(List.of(second, first, last)), "reordered");
        refused(assemble(List.of(first, first, second, last)), "duplicated");
        refused(assemble(List.of(first, last)), "one removed");
        refused(assemble(List.of(first, second, last, last)), "after the last");
        refused(Arrays.copyOf(original, original.length + 1), "a byte more");
        byte[] early = second.clone();
        early[0] = 1;
        refused(assemble(List.of(first, early)), "marked as the last");

        // The control: put back together as it was, it restores.
        Files.write(backup, assemble(blocks));
        new Restore(foldersAt(temporary.resolve("destino")), clock)
                .withPassword(backup, PASSWORD.toCharArray()).close();
    }
}
