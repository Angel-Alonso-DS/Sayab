package app.sayab;

import app.sayab.db.Database;
import app.sayab.db.SampleData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class TestData {

    public static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private TestData() {
    }

    /** Quote and non-ASCII character included on purpose, to exercise key escaping. */
    public static char[] password() {
        return "Clave-de-prueba 'P0' ñ-7391".toCharArray();
    }

    public static Database seeded(Path directory) throws SQLException, IOException {
        Database database = Database.create(directory.resolve(Database.FILE_NAME), password());
        SampleData.generate(database, directory, TODAY);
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
}
