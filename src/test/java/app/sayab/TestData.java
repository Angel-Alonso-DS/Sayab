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

    private static final long DOCTOR_ID = 1;

    private TestData() {
    }

    /** Quote and non-ASCII character included on purpose, to exercise key escaping. */
    public static char[] password() {
        return "Clave-de-prueba 'P0' ñ-7391".toCharArray();
    }

    public static Database seeded(Path directory) throws SQLException, IOException {
        Database database = Database.create(directory.resolve(Database.FILE_NAME), password());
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

    /** The obviously fictitious data set, for the reference schema v2. */
    private static void insert(Connection connection, Path directory)
            throws SQLException, IOException {
        // Only a stand-in for a PDF: no test parses it.
        byte[] document = "%PDF-1.4\n% Documento ficticio de prueba\n%%EOF\n"
                .getBytes(StandardCharsets.US_ASCII);
        Path file = directory.resolve(DOCUMENT_PATH);
        Files.createDirectories(file.getParent());
        Files.write(file, document);

        connection.setAutoCommit(false);
        update(connection,
                "INSERT INTO usuarios (id, nombre_completo, usuario, password_hash)"
                        + " VALUES (?, ?, ?, ?)",
                DOCTOR_ID, "Médica Prueba", "prueba", "SIN-HASH-PRUEBA");
        for (int i = 1; i <= 10; i++) {
            update(connection,
                    "INSERT INTO pacientes (id, nombre, apellido_paterno, sexo,"
                            + " fecha_nacimiento, telefono) VALUES (?, ?, ?, ?, ?, ?)",
                    i, "Paciente", "Prueba %02d".formatted(i), i % 2 == 0 ? "M" : "F",
                    LocalDate.of(1970 + i * 3, 1, i).toString(), "555-000-%04d".formatted(i));
        }
        LocalDate monday = TODAY.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int i = 0; i < 15; i++) {
            LocalTime start = LocalTime.of(9 + (i / 5) * 2, 0);
            update(connection,
                    "INSERT INTO citas (paciente_id, medico_id, fecha, hora_inicio, hora_fin)"
                            + " VALUES (?, ?, ?, ?, ?)",
                    i % 10 + 1, DOCTOR_ID, monday.plusDays(i % 5).toString(), start.toString(),
                    start.plusMinutes(30).toString());
        }
        // One closed and one open consultation, both for the first patient.
        String closedOn = TODAY.minusDays(7) + " 10:00:00";
        update(connection,
                "INSERT INTO consultas (id, paciente_id, medico_id, fecha, motivo, diagnostico,"
                        + " estado, fecha_cierre, firmada_por)"
                        + " VALUES (1, 1, ?, ?, ?, ?, 'cerrada', ?, ?)",
                DOCTOR_ID, closedOn, REASON_TEXT, DIAGNOSIS_TEXT, closedOn, DOCTOR_ID);
        update(connection,
                "INSERT INTO consultas (id, paciente_id, medico_id, fecha, motivo, diagnostico)"
                        + " VALUES (2, 1, ?, ?, ?, ?)",
                DOCTOR_ID, TODAY + " 09:00:00", REASON_TEXT, DIAGNOSIS_TEXT);
        update(connection,
                "INSERT INTO documentos (paciente_id, nombre_archivo, ruta_archivo, tipo,"
                        + " tamano_bytes, hash_integridad, mime_type, subido_por)"
                        + " VALUES (1, ?, ?, 'otro', ?, ?, 'application/pdf', ?)",
                file.getFileName().toString(), DOCUMENT_PATH, document.length,
                sha256(document), DOCTOR_ID);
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
