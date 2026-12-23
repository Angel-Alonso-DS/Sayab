package app.sayab.db;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Read-only snapshot of what the proof-of-concept screens show. */
public record ClinicData(
        String doctorName,
        List<Patient> patients,
        List<Appointment> appointments,
        List<Consultation> consultations,
        List<StoredDocument> documents) {

    public record Patient(long id, String fullName, String surname, String sex,
            LocalDate birthDate, String phone, LocalDate registeredOn) {
    }

    public record Appointment(long patientId, LocalDate date, LocalTime start, LocalTime end,
            String status) {
    }

    public record Consultation(long patientId, String date, String reason, String diagnosis,
            String status) {
    }

    public record StoredDocument(long patientId, String name, String path) {
    }

    public static ClinicData load(Database database) throws SQLException {
        return new ClinicData(
                query(database, "SELECT nombre_completo FROM usuarios ORDER BY id LIMIT 1",
                        row -> row.getString(1)).getFirst(),
                query(database, "SELECT id, nombre || ' ' || apellido_paterno"
                        + " || COALESCE(' ' || apellido_materno, ''), apellido_paterno, sexo,"
                        + " fecha_nacimiento, telefono, date(fecha_registro)"
                        + " FROM pacientes WHERE activo = 1 ORDER BY id",
                        row -> new Patient(row.getLong(1), row.getString(2), row.getString(3),
                                row.getString(4), LocalDate.parse(row.getString(5)),
                                row.getString(6), LocalDate.parse(row.getString(7)))),
                query(database, "SELECT paciente_id, fecha, hora_inicio, hora_fin, estado"
                        + " FROM citas ORDER BY fecha, hora_inicio",
                        row -> new Appointment(row.getLong(1),
                                LocalDate.parse(row.getString(2)),
                                LocalTime.parse(row.getString(3)),
                                LocalTime.parse(row.getString(4)), row.getString(5))),
                query(database, "SELECT paciente_id, fecha, motivo, diagnostico, estado"
                        + " FROM consultas ORDER BY fecha DESC",
                        row -> new Consultation(row.getLong(1), row.getString(2),
                                row.getString(3), row.getString(4), row.getString(5))),
                query(database, "SELECT paciente_id, nombre_archivo, ruta_archivo"
                        + " FROM documentos WHERE activo = 1 ORDER BY id",
                        row -> new StoredDocument(row.getLong(1), row.getString(2),
                                row.getString(3))));
    }

    private interface RowMapper<T> {
        T map(ResultSet row) throws SQLException;
    }

    private static <T> List<T> query(Database database, String sql, RowMapper<T> mapper)
            throws SQLException {
        try (PreparedStatement statement = database.connection().prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            List<T> rows = new ArrayList<>();
            while (result.next()) {
                rows.add(mapper.map(result));
            }
            return List.copyOf(rows);
        }
    }
}
