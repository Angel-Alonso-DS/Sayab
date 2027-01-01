package app.sayab.clinic;

import app.sayab.ThreadGuard;
import app.sayab.AppLog;
import app.sayab.db.Database;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.sqlite.Function;

/**
 * The connection shared by the services: transactions, statements, the audit log and the
 * translation of database errors. There is one connection, so access is synchronized.
 */
final class Store {

    /** Statements run inside a transaction or a read. */
    @FunctionalInterface
    interface Work<T> {
        T run() throws SQLException;
    }

    /** Reads one row. */
    @FunctionalInterface
    interface Row<T> {
        T read(ResultSet result) throws SQLException;
    }

    private static final Logger LOG = Logger.getLogger(Store.class.getName());
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");
    private static final Pattern MARKS = Pattern.compile("\\p{Mn}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final Database database;
    private final Clock clock;
    private boolean inTransaction;

    Store(Database database, Clock clock) {
        this.database = database;
        this.clock = clock;
        try {
            registerFunctions();
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    private void registerFunctions() throws SQLException {
        register("sayab_fold", Store::fold);
        register("sayab_digits", Store::digits);
    }

    /** Runs work on the database file with the connection closed; nothing else runs meanwhile. */
    synchronized void whileClosed(byte[] key, Database.FileWork work) throws IOException {
        ThreadGuard.check();
        if (inTransaction) {
            throw new IllegalStateException("A transaction is in progress");
        }
        try {
            try {
                database.whileClosed(key, work);
            } finally {
                if (!database.connection().isClosed()) {
                    registerFunctions();
                }
            }
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    /** Lower case, without accents (so "ñ" equals "n") and with single spaces. */
    static String fold(String text) {
        if (text == null) {
            return "";
        }
        String bare = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("");
        return SPACES.matcher(bare.toLowerCase(Locale.ROOT)).replaceAll(" ").strip();
    }

    static String digits(String text) {
        return text == null ? "" : text.replaceAll("[^0-9]", "");
    }

    // Only used in queries, never in the schema, so other tools can still open the database.
    private void register(String name, java.util.function.UnaryOperator<String> function)
            throws SQLException {
        Function.create(database.connection(), name, new Function() {
            @Override
            protected void xFunc() throws SQLException {
                result(function.apply(value_text(0)));
            }
        }, 1, Function.FLAG_DETERMINISTIC);
    }

    /** Now in UTC, in the format of the record timestamps. */
    String now() {
        return stamp(clock.instant());
    }

    /** The local date of the clock. */
    LocalDate today() {
        return LocalDate.now(clock);
    }

    private static final DateTimeFormatter LOCAL =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm");

    /** Now in local time, in the format of the times of the agenda. */
    String localNow() {
        return LOCAL.format(LocalDateTime.now(clock));
    }

    /** A time of the agenda as an instant; null stays null. */
    Instant local(String value) {
        return value == null ? null
                : LocalDateTime.parse(value, LOCAL).atZone(clock.getZone()).toInstant();
    }

    static String stamp(Instant instant) {
        return STAMP.format(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
    }

    /** A record timestamp, stored in UTC. */
    static Instant stamp(String value) {
        return value == null ? null
                : LocalDateTime.parse(value, STAMP).toInstant(ZoneOffset.UTC);
    }

    /** Runs the work atomically. A call made from inside another one joins it. */
    synchronized <T> T transaction(Work<T> work) {
        ThreadGuard.check();
        if (inTransaction) {
            return read(work);
        }
        try {
            Connection connection = database.connection();
            connection.setAutoCommit(false);
            inTransaction = true;
            boolean committed = false;
            try {
                T result = work.run();
                connection.commit();
                committed = true;
                return result;
            } finally {
                inTransaction = false;
                if (!committed) {
                    connection.rollback();
                }
                connection.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    synchronized <T> T read(Work<T> work) {
        ThreadGuard.check();
        try {
            return work.run();
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    int update(String sql, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(sql, values)) {
            return statement.executeUpdate();
        }
    }

    /** Inserts a row and returns its identifier. */
    long insert(String sql, Object... values) throws SQLException {
        update(sql, values);
        try (Statement statement = database.connection().createStatement();
                ResultSet result = statement.executeQuery("SELECT last_insert_rowid()")) {
            result.next();
            return result.getLong(1);
        }
    }

    <T> List<T> list(String sql, Row<T> row, Object... values) throws SQLException {
        try (PreparedStatement statement = prepare(sql, values);
                ResultSet result = statement.executeQuery()) {
            List<T> rows = new ArrayList<>();
            while (result.next()) {
                rows.add(row.read(result));
            }
            return rows;
        }
    }

    <T> Optional<T> optional(String sql, Row<T> row, Object... values) throws SQLException {
        return list(sql, row, values).stream().findFirst();
    }

    /** The only row of the query; {@link ClinicException.NotFound} if there is none. */
    <T> T one(String sql, Row<T> row, Object... values) throws SQLException {
        return optional(sql, row, values).orElseThrow(ClinicException.NotFound::new);
    }

    private PreparedStatement prepare(String sql, Object... values) throws SQLException {
        PreparedStatement statement = database.connection().prepareStatement(sql);
        for (int i = 0; i < values.length; i++) {
            Object value = values[i];
            statement.setObject(i + 1,
                    value instanceof LocalDate date ? date.toString() : value);
        }
        return statement;
    }

    /** Adds a row to the audit log, in the transaction of the operation. */
    void audit(String action, String entity, long id) throws SQLException {
        audit(action, entity, id, null);
    }

    void audit(String action, String entity, long id, String field) throws SQLException {
        log(action, entity, id, field, now());
    }

    /** A row of the audit log about no record in particular, as of {@code when}. */
    void audit(String action, Instant when) throws SQLException {
        log(action, null, null, null, stamp(when));
    }

    /** A row about a record that may have no identifier. */
    void auditRecord(String action, String entity, Long id) throws SQLException {
        log(action, entity, id, null, now());
    }

    private void log(String action, String entity, Long id, String field, String date)
            throws SQLException {
        if (optional("SELECT 1 FROM usuario", result -> true).isEmpty()) {
            throw new ClinicException.ProfileRequired();
        }
        update("INSERT INTO registro_actividad (accion, entidad, entidad_id, campo, fecha)"
                + " VALUES (?, ?, ?, ?, ?)", action, entity, id, field, date);
    }

    Instant instant() {
        return clock.instant();
    }

    /** The messages of the triggers become domain errors. Only class and code are logged. */
    private static ClinicException translate(SQLException error) {
        String message = String.valueOf(error.getMessage());
        // The rules a user can run into; anything else is a failure.
        if (Stream.of("se encima", "El paciente ya existe", "datos incompletos", "vacia",
                "tiene una nota vigente").anyMatch(message::contains)) {
            AppLog.refusal(LOG, "Operation refused", error);
        } else {
            AppLog.failure(LOG, "Operation failed", error);
        }
        if (message.contains("se encima")) {
            return new ClinicException.SlotTaken();
        }
        if (message.contains("El paciente ya existe")) {
            return new ClinicException.DuplicateCurp();
        }
        if (message.contains("datos incompletos")) {
            return new ClinicException.MissingData("Falta completar el alta del paciente.");
        }
        if (message.contains("vacia")) {
            return new ClinicException.MissingData("No se puede cerrar una nota vacía.");
        }
        if (message.contains("tiene una nota vigente")) {
            return new ClinicException.NotAllowed("La cita tiene una nota vigente.");
        }
        // 19 is SQLITE_CONSTRAINT.
        return (error.getErrorCode() & 0xff) == 19
                ? new ClinicException.NotAllowed("La operación no está permitida.")
                : new ClinicException("No se pudo terminar. Intente de nuevo y, si vuelve"
                    + " a pasar, cierre y abra Sayab.");
    }
}
