package app.sayab.documents;

import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * What PDFBox and fontbox report, through commons-logging, to java.util.logging. Only warnings
 * and errors pass, and without their message or exception: both may quote the file (RNF-03).
 * What stays is which class complained, in the log of Sayab.
 */
final class LibraryLogs {

    private static final Logger LOG = Logger.getLogger(LibraryLogs.class.getName());

    // Held strongly so that the settings survive garbage collection.
    private static final List<Logger> LIBRARIES = List.of(
            Logger.getLogger("org.apache.pdfbox"), Logger.getLogger("org.apache.fontbox"));

    private static final Handler WITHOUT_CONTENT = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                String name = record.getLoggerName();
                LOG.warning("PDF library " + record.getLevel().getName() + " ["
                        + name.substring(name.lastIndexOf('.') + 1) + "]");
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    private LibraryLogs() {
    }

    static synchronized void install() {
        for (Logger library : LIBRARIES) {
            library.setLevel(Level.WARNING);
            // The handlers above would write the message.
            library.setUseParentHandlers(false);
            if (library.getHandlers().length == 0) {
                library.addHandler(WITHOUT_CONTENT);
            }
        }
    }
}
