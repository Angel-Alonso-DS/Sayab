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
    public static final String MIGRATION_RESOURCE = "/migracion_v4.sql";
    /** The {@code PRAGMA user_version} of an up to date database. */
    public static final int SCHEMA_VERSION = 4;
    /** Length in bytes of the raw database key. */
    public static final int KEY_LENGTH = 32;

    private static final Logger LOG = Logger.getLogger(Database.class.getName());

    // The driver traces every statement it runs, including "pragma key" with the key in
    // clear, to java.util.logging unless SLF4J is on the class path. Held strongly so that the
    // level survives garbage collection.
    private static final Logger DRIVER_LOG = Logger.getLogger("org.sqlite");

    static {
        DRIVER_LOG.setLevel(Level.OFF);
    }

    /** The key is right, but the database has a schema version that cannot be used. */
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

    /** Creates a new encrypted database in WAL mode with the current schema. */
    public static Database create(Path file, byte[] key) throws SQLException, IOException {
        requireKey(key);
        if (Files.exists(file)) {
            throw new FileAlreadyExistsException(file.toString());
        }
        String schema = readScript(SCHEMA_RESOURCE);
        String migration = readScript(MIGRATION_RESOURCE);
        Connection connection = connect(file, key);
        try {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA journal_mode = WAL");
            }
            apply(connection, schema, migration);
        } catch (SQLException e) {
            connection.close();
            Files.deleteIfExists(file);
            throw e;
        }
        LOG.info("Database created");
        return new Database(connection);
    }

    /**
     * Opens an existing database, migrating it first if it has schema version 3. Fails if the
     * key is wrong, the version is another one or the migrated database does not pass the checks;
     * in that last case it stays as it was.
     */
    public static Database open(Path file, byte[] key) throws SQLException, IOException {
        requireKey(key);
        if (!Files.isRegularFile(file)) {
            throw new NoSuchFileException(file.toString());
        }
        Connection connection = connect(file, key);
        try {
            int version = version(connection);
            if (version == 3) {
                apply(connection, readScript(MIGRATION_RESOURCE));
                LOG.info("Database migrated");
            } else if (version != SCHEMA_VERSION) {
                throw new SchemaVersionException(version);
            }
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

    private static int version(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA user_version")) {
            result.next();
            return result.getInt(1);
        }
    }

    /** Runs the scripts and checks the result, all in one transaction. */
    private static void apply(Connection connection, String... scripts) throws SQLException {
        connection.setAutoCommit(false);
        boolean committed = false;
        try (Statement statement = connection.createStatement()) {
            for (String script : scripts) {
                statement.executeUpdate(script);
            }
            try (ResultSet broken = statement.executeQuery("PRAGMA foreign_key_check")) {
                if (broken.next()) {
                    throw new SQLException("Foreign key check failed");
                }
            }
            try (ResultSet result = statement.executeQuery("PRAGMA integrity_check")) {
                if (!result.next() || !"ok".equals(result.getString(1))) {
                    throw new SQLException("Integrity check failed");
                }
            }
            connection.commit();
            committed = true;
        } finally {
            if (!committed) {
                connection.rollback();
            }
            connection.setAutoCommit(true);
        }
    }

    private static void requireKey(byte[] key) {
        if (key == null || key.length != KEY_LENGTH) {
            throw new IllegalArgumentException("A key of 32 bytes is required");
        }
    }

    private static Connection connect(Path file, byte[] key) throws SQLException {
        // A raw key skips the key derivation of the driver. The driver turns it into a String,
        // which cannot be wiped from memory.
        Connection connection = SQLiteMCChacha20Config.getDefault()
                .withRawUnsaltedKey(key.clone())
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

    private static String readScript(String resource) throws IOException {
        try (InputStream in = Database.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("Schema resource not found");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
