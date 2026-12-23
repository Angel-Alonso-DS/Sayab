package app.sayab.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HexFormat;
import java.util.logging.Logger;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** Generates the obviously fictitious data set of the proof of concept. */
public final class SampleData {

    public static final String DOCUMENTS_DIRECTORY = "documents";
    public static final String DOCUMENT_PATH = DOCUMENTS_DIRECTORY + "/documento-prueba.pdf";
    public static final String REASON_TEXT = "MOTIVO-CLINICO-DE-PRUEBA";
    public static final String DIAGNOSIS_TEXT = "DIAGNOSTICO-CLINICO-DE-PRUEBA";
    public static final int PATIENTS = 10;
    public static final int APPOINTMENTS = 15;

    private static final Logger LOG = Logger.getLogger(SampleData.class.getName());
    private static final long DOCTOR_ID = 1;

    private SampleData() {
    }

    /** Fills an empty database and writes the test PDF under {@code dataDirectory}. */
    public static void generate(Database database, Path dataDirectory, LocalDate today)
            throws SQLException, IOException {
        Path pdf = dataDirectory.resolve(DOCUMENT_PATH);
        Files.createDirectories(pdf.getParent());
        writePdf(pdf);

        Connection connection = database.connection();
        connection.setAutoCommit(false);
        try {
            insertDoctor(connection);
            insertPatients(connection);
            insertAppointments(connection, today);
            insertConsultations(connection, today);
            insertDocument(connection, pdf);
            connection.commit();
        } catch (SQLException | IOException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
        LOG.info("Sample data generated");
    }

    private static void insertDoctor(Connection connection) throws SQLException {
        // Placeholder account: the proof of concept has no login.
        update(connection,
                "INSERT INTO usuarios (id, nombre_completo, usuario, password_hash)"
                        + " VALUES (?, ?, ?, ?)",
                DOCTOR_ID, "Médica Prueba", "prueba", "SIN-HASH-PRUEBA");
    }

    private static void insertPatients(Connection connection) throws SQLException {
        for (int i = 1; i <= PATIENTS; i++) {
            update(connection,
                    "INSERT INTO pacientes (id, nombre, apellido_paterno, sexo,"
                            + " fecha_nacimiento, telefono) VALUES (?, ?, ?, ?, ?, ?)",
                    i, "Paciente", "Prueba %02d".formatted(i), i % 2 == 0 ? "M" : "F",
                    LocalDate.of(1970 + i * 3, 1, i).toString(), "555-000-%04d".formatted(i));
        }
    }

    /** Spreads the appointments over Monday to Friday of the week of {@code today}. */
    private static void insertAppointments(Connection connection, LocalDate today)
            throws SQLException {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int i = 0; i < APPOINTMENTS; i++) {
            LocalDate day = monday.plusDays(i % 5);
            LocalTime start = LocalTime.of(9 + (i / 5) * 2, 0);
            String status = day.isBefore(today) ? "completada" : "agendada";
            if (i == APPOINTMENTS - 1) {
                status = "cancelada";
            }
            update(connection,
                    "INSERT INTO citas (paciente_id, medico_id, fecha, hora_inicio, hora_fin,"
                            + " estado) VALUES (?, ?, ?, ?, ?, ?)",
                    i % PATIENTS + 1, DOCTOR_ID, day.toString(), start.toString(),
                    start.plusMinutes(30).toString(), status);
        }
    }

    /** One closed and one open consultation, both for the first patient. */
    private static void insertConsultations(Connection connection, LocalDate today)
            throws SQLException {
        String closedOn = today.minusDays(7) + " 10:00:00";
        update(connection,
                "INSERT INTO consultas (id, paciente_id, medico_id, fecha, motivo, diagnostico,"
                        + " estado, fecha_cierre, firmada_por)"
                        + " VALUES (1, 1, ?, ?, ?, ?, 'cerrada', ?, ?)",
                DOCTOR_ID, closedOn, REASON_TEXT, DIAGNOSIS_TEXT, closedOn, DOCTOR_ID);
        update(connection,
                "INSERT INTO consultas (id, paciente_id, medico_id, fecha, motivo, diagnostico)"
                        + " VALUES (2, 1, ?, ?, ?, ?)",
                DOCTOR_ID, today + " 09:00:00", REASON_TEXT, DIAGNOSIS_TEXT);
    }

    private static void insertDocument(Connection connection, Path pdf)
            throws SQLException, IOException {
        byte[] content = Files.readAllBytes(pdf);
        update(connection,
                "INSERT INTO documentos (paciente_id, nombre_archivo, ruta_archivo, tipo,"
                        + " tamano_bytes, hash_integridad, mime_type, subido_por)"
                        + " VALUES (1, ?, ?, 'otro', ?, ?, 'application/pdf', ?)",
                pdf.getFileName().toString(), DOCUMENT_PATH, content.length, sha256(content),
                DOCTOR_ID);
    }

    private static void writePdf(Path file) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 18);
                content.newLineAtOffset(72, 700);
                content.showText("Documento de prueba de Sayab. Datos ficticios.");
                content.endText();
            }
            document.save(file.toFile());
        }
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
