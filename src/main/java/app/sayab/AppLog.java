package app.sayab;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Application log. Messages describe events only: never clinical data, passwords or exception
 * messages, which may echo the values that caused them (RNF-03).
 */
public final class AppLog {

    public static final String FILE_NAME = "sayab.log";

    // Held strongly so the handler is not lost if the logger is garbage collected.
    private static final Logger ROOT = Logger.getLogger("app.sayab");

    private AppLog() {
    }

    /** Appends the application log to {@code directory}. The caller removes the handler. */
    public static Handler install(Path directory) throws IOException {
        Files.createDirectories(directory);
        FileHandler handler = new FileHandler(
                directory.resolve(FILE_NAME).toString().replace("%", "%%"), true);
        handler.setEncoding("UTF-8");
        handler.setFormatter(new SimpleFormatter());
        ROOT.addHandler(handler);
        return handler;
    }

    public static void uninstall(Handler handler) {
        ROOT.removeHandler(handler);
        handler.close();
    }

    /** Records a failure by exception type and database error code only. */
    public static void failure(Logger logger, String event, Throwable error) {
        logger.severe(describe(event, error));
    }

    /** The same for what the rules refuse in normal use: nothing is broken. */
    public static void refusal(Logger logger, String event, Throwable error) {
        logger.info(describe(event, error));
    }

    private static String describe(String event, Throwable error) {
        String code = error instanceof SQLException sql ? " code " + sql.getErrorCode() : "";
        return event + " [" + error.getClass().getName() + code + "]";
    }
}
