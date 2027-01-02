package app.sayab.perf;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Random;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;

/** Made-up PDF files. */
public final class PdfSamples {

    private static final String[] WORDS = {"dato", "ficticio", "de", "prueba", "estudio",
        "control", "medida", "valor", "normal", "texto", "inventado", "hoja"};

    private PdfSamples() {
    }

    /** Looks like a scanned sheet: a grainy background with dark strokes. */
    public static byte[] jpeg(Random random, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int grey = 222 + random.nextInt(34);
                image.setRGB(x, y, grey << 16 | grey << 8 | grey);
            }
        }
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(40, 40, 48));
        for (int y = height / 12; y < height * 11 / 12; y += height / 40) {
            for (int x = width / 12; x < width * 10 / 12; x += 12 + random.nextInt(30)) {
                graphics.fillRect(x, y, 6 + random.nextInt(18), height / 90);
            }
        }
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    /** Letter pages, each one a full-page JPEG, until the file is about {@code bytes} long. */
    public static byte[] scanned(long bytes, int width, int height) throws IOException {
        Random random = new Random(1);
        try (PDDocument document = new PDDocument()) {
            long written = 0;
            while (true) {
                byte[] jpeg = jpeg(random, width, height);
                if (written > 0 && written + jpeg.length > bytes) {
                    break;
                }
                written += jpeg.length;
                PDPage page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.drawImage(JPEGFactory.createFromByteArray(document, jpeg), 0, 0,
                            page.getMediaBox().getWidth(), page.getMediaBox().getHeight());
                }
            }
            return save(document);
        }
    }

    /** Pages of text in a standard font, which is not embedded in the file. */
    public static byte[] text(int pages) throws IOException {
        Random random = new Random(2);
        try (PDDocument document = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int i = 0; i < pages; i++) {
                PDPage page = new PDPage(PDRectangle.LETTER);
                document.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(font, 10);
                    content.setLeading(13);
                    content.newLineAtOffset(54, 738);
                    for (int line = 0; line < 52; line++) {
                        StringBuilder text = new StringBuilder();
                        while (text.length() < 90) {
                            text.append(WORDS[random.nextInt(WORDS.length)]).append(' ')
                                    .append(random.nextInt(1000)).append(' ');
                        }
                        content.showText(text.toString());
                        content.newLine();
                    }
                    content.endText();
                }
            }
            return save(document);
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }
}
