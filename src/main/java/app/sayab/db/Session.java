package app.sayab.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.logging.Logger;

/** An unlocked database together with the data the screens show. */
public record Session(Database database, ClinicData data) {

    private static final Logger LOG = Logger.getLogger(Session.class.getName());

    /** The database opened with the password, but its data could not be read. */
    public static final class DataLoadException extends Exception {

        private static final long serialVersionUID = 1L;

        DataLoadException(Throwable cause) {
            super("The data could not be loaded", cause);
        }
    }

    /**
     * Opens the database of {@code dataDirectory}, creating it with sample data if there is none,
     * and reads it. If the reading fails the connection is closed.
     */
    public static Session open(Path dataDirectory, char[] password, LocalDate today)
            throws SQLException, IOException, DataLoadException {
        Database database = openOrCreate(dataDirectory, password, today);
        try {
            return new Session(database, ClinicData.load(database));
        } catch (SQLException | RuntimeException e) {
            try {
                database.close();
            } catch (SQLException closing) {
                e.addSuppressed(closing);
            }
            throw new DataLoadException(e);
        }
    }

    private static Database openOrCreate(Path dataDirectory, char[] password, LocalDate today)
            throws SQLException, IOException {
        Path file = dataDirectory.resolve(Database.FILE_NAME);
        if (Files.exists(file)) {
            long start = System.nanoTime();
            Database opened = Database.open(file, password);
            // Read by the user to measure P0-11.
            LOG.info("Database open took " + (System.nanoTime() - start) / 1_000_000 + " ms");
            return opened;
        }
        Database created = Database.create(file, password);
        try {
            SampleData.generate(created, dataDirectory, today);
        } catch (SQLException | IOException e) {
            // Without its sample data the new database is useless: start over next time.
            created.close();
            Files.delete(file);
            throw e;
        }
        return created;
    }
}
