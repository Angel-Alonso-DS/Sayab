package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P7 probe: what is logged about a damaged PDF says nothing of the file. */
class PdfLogTest {

    // A made-up word that stands for something clinical inside the file.
    private static final String MARK = "MARCAFICTICIA";

    @TempDir
    Path folder;

    private static byte[] pdf(String catalog, String page, String content) {
        return ("%PDF-1.4\n"
                + "1 0 obj\n" + catalog + "\nendobj\n"
                + "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n"
                + "3 0 obj\n" + page + "\nendobj\n"
                + "4 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content
                + "\nendstream\nendobj\n"
                + "trailer\n<< /Root 1 0 R >>\n%%EOF\n").getBytes(StandardCharsets.US_ASCII);
    }

    private static final String CATALOG = "<< /Type /Catalog /Pages 2 0 R >>";
    private static final String PAGE =
            "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R >>";

    private static List<byte[]> damaged() {
        byte[] whole = pdf(CATALOG, PAGE, "BT (" + MARK + ") Tj ET");
        byte[] cut = java.util.Arrays.copyOf(whole, whole.length / 3);
        return List.of(
                cut,
                ("%PDF-1.4\n" + MARK).getBytes(StandardCharsets.US_ASCII),
                pdf("<< /Type /Catalog " + MARK + " /Pages 2 0 R >>", PAGE, ""),
                pdf(CATALOG, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200]"
                        + " /Contents 4 0 R /Rotate /" + MARK + " " + MARK + " >>", ""),
                // A font and an image that do not exist, and an operator that does not either.
                pdf(CATALOG, PAGE, "BT /" + MARK + " 12 Tf (x) Tj ET /" + MARK + " Do "
                        + MARK + " q Q Q Q"));
    }

    @Test
    void theLogOfADamagedPdfHasNeitherItsContentNorAPath() throws Exception {
        List<String> everywhere = new ArrayList<>();
        Handler root = new Handler() {
            @Override
            public void publish(LogRecord record) {
                everywhere.add(record.getLevel() + " " + new SimpleFormatter().format(record));
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger.getLogger("").addHandler(root);
        Handler file = AppLog.install(folder);
        try {
            for (byte[] content : damaged()) {
                try (PdfDocument pdf = PdfDocument.open(content)) {
                    for (int page = 0; page < pdf.pages(); page++) {
                        pdf.render(page, 96);
                    }
                } catch (DocumentException e) {
                    assertFalse(e.getMessage().contains(MARK));
                    assertTrue(e.getCause() == null);
                }
            }
            assertThrows(DocumentException.class, () -> PdfDocument.open(new byte[0]));
        } finally {
            AppLog.uninstall(file);
            Logger.getLogger("").removeHandler(root);
        }
        String log = read(folder.resolve(AppLog.FILE_NAME));
        assertTrue(log.contains("PDF library"), log);
        for (String text : List.of(log, String.join("\n", everywhere))) {
            assertFalse(text.contains(MARK), text);
            assertFalse(text.contains(folder.toString()), text);
            assertFalse(text.contains(".pdf"), text);
        }
        assertFalse(everywhere.stream().anyMatch(line -> line.startsWith("INFO ")
                && line.contains("org.apache")), everywhere.toString());
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
