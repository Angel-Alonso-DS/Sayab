package app.sayab.documents;

import app.sayab.ThreadGuard;
import java.awt.image.BufferedImage;
import java.io.IOException;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.FontMappers;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * A PDF held in memory, as it is once its document file has been decrypted. Nothing of it is
 * written to the disk. Not safe for use by several threads at once.
 */
public final class PdfDocument implements AutoCloseable {

    static {
        // PDFBox reads embedded JPEG images through ImageIO, which by default caches the
        // stream in a file of the temporary directory.
        ImageIO.setUseCache(false);
        // To stand in for a font that a PDF does not carry, PDFBox scans the fonts of the
        // computer and writes a list of them in the home directory.
        FontMappers.set(new BundledFonts());
        LibraryLogs.install();
    }

    private final PDDocument document;
    private final PDFRenderer renderer;

    private PdfDocument(PDDocument document) {
        this.document = document;
        renderer = new PDFRenderer(document);
    }

    /** The bytes are used, not copied: they must not change until the document is closed. */
    public static PdfDocument open(byte[] content) throws DocumentException {
        ThreadGuard.check();
        try {
            return new PdfDocument(Loader.loadPDF(content, "", null, null,
                    IOUtils.createMemoryOnlyStreamCache()));
        } catch (IOException | RuntimeException e) {
            // Its message may quote the file: it goes no further.
            throw new DocumentException("No se pudo abrir el PDF.");
        }
    }

    public int pages() {
        return document.getNumberOfPages();
    }

    /** Draws a page, numbered from 0, at so many pixels per inch. */
    public Image render(int page, float dpi) throws DocumentException {
        ThreadGuard.check();
        try {
            BufferedImage drawn = renderer.renderImageWithDPI(page, dpi, ImageType.RGB);
            int width = drawn.getWidth();
            int height = drawn.getHeight();
            WritableImage image = new WritableImage(width, height);
            int[] row = new int[width];
            for (int y = 0; y < height; y++) {
                drawn.getRGB(0, y, width, 1, row, 0, width);
                image.getPixelWriter().setPixels(0, y, width, 1,
                        PixelFormat.getIntArgbInstance(), row, 0, width);
            }
            return image;
        } catch (IOException | RuntimeException e) {
            throw new DocumentException("No se pudo mostrar la página.");
        }
    }

    @Override
    public void close() {
        try {
            document.close();
        } catch (IOException e) {
            // Nothing was written: there is nothing to lose.
        }
    }
}
