package app.sayab.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.sqlite.mc.SQLiteMCChacha20Config;

/** An open connection to the encrypted database. */
public final class Database implements AutoCloseable {

    public static final String FILE_NAME = "sayab.db";
    public static final String SCHEMA_RESOURCE = "/esquema_v3.sql";
    /** The {@code PRAGMA user_version} that the schema sets. */
    public static final int SCHEMA_VERSION = 3;

    /** PBKDF2 iterations of the database key, the same as those of the backup key. */
    static final int KDF_ITERATIONS = 600_000;

    private static final Logger LOG = Logger.getLogger(Database.class.getName());

    // The driver traces every statement it runs, including "pragma key" with the password in
    // clear, to java.util.logging unless SLF4J is on the class path. Held strongly so that the
    // level survives garbage collection.
    private static final Logger DRIVER_LOG = Logger.getLogger("org.sqlite");

    static {
        DRIVER_LOG.setLevel(Level.OFF);
    }

    /** The password is right, but the database has another schema version. */
    public static final class SchemaVersionException extends SQLException {

        private static final long serialVersionUID = 1L;

        SchemaVersionException(int found) {
            super("Unsupported database version " + found + ", expected " + SCHEMA_VERSION);
        }
    }

    private final Connection connection;

    private Database(Connection connection) {
        this.connection = connection;
    }

    /** Creates a new encrypted database in WAL mode with schema version 3. */
    public static Database create(Path file, char[] password) throws SQLException, IOException {
        requirePassword(password);
        if (Files.exists(file)) {
            throw new FileAlreadyExistsException(file.toString());
        }
        String schema = readSchema();
        Connection connection = connect(file, password);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode = WAL");
            connection.setAutoCommit(false);
            statement.executeUpdate(schema);
            connection.commit();
            connection.setAutoCommit(true);
        } catch (SQLException e) {
            connection.close();
            Files.deleteIfExists(file);
            throw e;
        }
        LOG.info("Database created");
        return new Database(connection);
    }

    /** Opens an existing database. Fails if the password or the schema version is wrong. */
    public static Database open(Path file, char[] password) throws SQLException, IOException {
        requirePassword(password);
        if (!Files.isRegularFile(file)) {
            throw new NoSuchFileException(file.toString());
        }
        Connection connection = connect(file, password);
        try {
            requireSchemaVersion(connection);
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        LOG.info("Database opened");
        return new Database(connection);
    }

    public Connection connection() {
        return connection;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }

    // There is no migration from earlier versions: no real data exists in them.
    private static void requireSchemaVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            result.next();
            int version = result.getInt(1);
            if (version != SCHEMA_VERSION) {
                throw new SchemaVersionException(version);
            }
        }
    }

    private static void requirePassword(char[] password) {
        // The driver skips encryption altogether when the key is empty.
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("A password is required");
        }
    }

    private static Connection connect(Path file, char[] password) throws SQLException {
        // The driver only accepts the key as a String, which cannot be wiped from memory.
        Connection connection = SQLiteMCChacha20Config.getDefault()
                .setKdfIter(KDF_ITERATIONS)
                .withKey(new String(password))
                .build()
                .createConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            // Without it, REPLACE deletes rows without firing the delete triggers that keep
            // closed notes immutable. The schema does not depend on it.
            statement.execute("PRAGMA recursive_triggers = ON");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    private static String readSchema() throws IOException {
        try (InputStream in = Database.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            if (in == null) {
                throw new IOException("Schema resource not found");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
