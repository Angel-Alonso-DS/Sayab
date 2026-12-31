package app.sayab;

import app.sayab.backup.BackupService;
import app.sayab.db.Database;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

public final class TestData {

    public static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    public static final String DOCUMENT_PATH =
            BackupService.DOCUMENTS_DIRECTORY + "/documento-prueba.pdf";
    public static final String REASON_TEXT = "MOTIVO-CLINICO-DE-PRUEBA";
    public static final String DIAGNOSIS_TEXT = "DIAGNOSTICO-CLINICO-DE-PRUEBA";

    public static final String DOCTOR_NAME = "Médica Prueba";
    public static final String DOCTOR_LICENCE = "CEDULA-PRUEBA-000";

    private TestData() {
    }

    /** Quote and non-ASCII character included on purpose, to exercise key escaping. */
    public static char[] password() {
        return "Clave-de-prueba 'P0' ñ-7391".toCharArray();
    }

    /** A fixed database key, for the tests that do not need a key file. */
    public static byte[] databaseKey() {
        byte[] key = new byte[Database.KEY_LENGTH];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i * 7 + 1);
        }
        return key;
    }

    public static Database seeded(Path directory) throws SQLException, IOException {
        return seeded(directory, databaseKey());
    }

    public static Database seeded(Path directory, byte[] key)
            throws SQLException, IOException {
        Database database = Database.create(directory.resolve(Database.FILE_NAME), key);
        insert(database.connection(), directory);
        return database;
    }

    public static boolean contains(Path file, String text) throws IOException {
        String bytes = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
        String needle =
                new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        return bytes.contains(needle);
    }

    public static List<String> rows(Connection connection, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(sql)) {
            ResultSetMetaData metaData = result.getMetaData();
            while (result.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= metaData.getColumnCount(); i++) {
                    row.append(result.getString(i)).append('|');
                }
                rows.add(row.toString());
            }
        }
        return rows;
    }

    /** The obviously fictitious data set. */
    public static void insert(Connection connection, Path directory)
            throws SQLException, IOException {
        // Only a stand-in for a PDF: no test parses it.
        byte[] document = "%PDF-1.4\n% Documento ficticio de prueba\n%%EOF\n"
                .getBytes(StandardCharsets.US_ASCII);
        Path file = directory.resolve(DOCUMENT_PATH);
        Files.createDirectories(file.getParent());
        Files.write(file, document);

        connection.setAutoCommit(false);
        update(connection, "INSERT INTO usuario (id, nombre, cedula_profesional) VALUES (1, ?, ?)",
                DOCTOR_NAME, DOCTOR_LICENCE);
        for (int i = 1; i <= 10; i++) {
            update(connection,
                    "INSERT INTO pacientes (id, nombre, apellido_paterno, sexo,"
                            + " fecha_nacimiento, grupo_sanguineo, telefono, estado)"
                            + " VALUES (?, ?, ?, ?, ?, 'desconocido', ?, 'activo')",
                    i, "Paciente", "Prueba %02d".formatted(i), i % 2 == 0 ? "M" : "F",
                    LocalDate.of(1970 + i * 3, 1, i).toString(), "555-000-%04d".formatted(i));
        }
        LocalDate monday = TODAY.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int i = 0; i < 15; i++) {
            LocalTime start = LocalTime.of(9 + (i / 5) * 2, 0);
            update(connection,
                    "INSERT INTO citas (paciente_id, inicio, duracion_min) VALUES (?, ?, 50)",
                    i % 10 + 1, monday.plusDays(i % 5) + " " + start);
        }
        // One closed note and one draft, both for the first patient.
        update(connection,
                "INSERT INTO notas (id, paciente_id, tipo, motivo, diagnostico)"
                        + " VALUES (1, 1, 'primera', ?, ?)",
                REASON_TEXT, DIAGNOSIS_TEXT);
        update(connection,
                "UPDATE notas SET estado = 'cerrada', cerrada_en = ?, firmada_por = 1,"
                        + " firmante_nombre = ?, firmante_cedula = ?, hash_contenido = 'hash'"
                        + " WHERE id = 1",
                TODAY.minusDays(7) + " 10:00:00", DOCTOR_NAME, DOCTOR_LICENCE);
        update(connection,
                "INSERT INTO notas (id, paciente_id, tipo, motivo, diagnostico)"
                        + " VALUES (2, 1, 'subsecuente', ?, ?)",
                REASON_TEXT, DIAGNOSIS_TEXT);
        update(connection,
                "INSERT INTO documentos (paciente_id, nombre_archivo, ruta_archivo, tipo,"
                        + " tamano_bytes, hash_integridad, mime_type)"
                        + " VALUES (1, ?, ?, 'otro', ?, ?, 'application/pdf')",
                file.getFileName().toString(), DOCUMENT_PATH, document.length,
                sha256(document));
        connection.commit();
        connection.setAutoCommit(true);
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void update(Connection connection, String sql, Object... values)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setObject(i + 1, values[i]);
            }
            statement.executeUpdate();
        }
    }
}
