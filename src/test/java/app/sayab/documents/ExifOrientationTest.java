package app.sayab.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** P7 probe: a photo taken sideways is seen upright. */
class ExifOrientationTest {

    private static final int WIDE = 64;
    private static final int HIGH = 32;

    @BeforeAll
    static void toolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException e) {
            // Another test has started it.
        }
        // Without it, closing the window of a later test would shut JavaFX down for the rest.
        Platform.setImplicitExit(false);
    }

    /** White, with the top left quarter black: as the sensor would have stored it. */
    private static byte[] photo() throws IOException {
        BufferedImage image = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, WIDE, HIGH);
        graphics.setColor(Color.BLACK);
        graphics.fillRect(0, 0, WIDE / 2, HIGH / 2);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    /** The same file with an APP1 segment that holds only the orientation. */
    private static byte[] oriented(byte[] jpeg, int orientation, ByteOrder order) {
        ByteBuffer tiff = ByteBuffer.allocate(26).order(order);
        tiff.put((order == ByteOrder.BIG_ENDIAN ? "MM" : "II")
                .getBytes(StandardCharsets.US_ASCII));
        tiff.putShort((short) 42).putInt(8).putShort((short) 1);
        tiff.putShort((short) 0x0112).putShort((short) 3).putInt(1)
                .putShort((short) orientation).putShort((short) 0).putInt(0);
        ByteBuffer file = ByteBuffer.allocate(jpeg.length + 10 + tiff.capacity());
        file.put(jpeg, 0, 2).putShort((short) 0xffe1).putShort((short) (8 + tiff.capacity()))
                .put("Exif\0\0".getBytes(StandardCharsets.US_ASCII)).put(tiff.array())
                .put(jpeg, 2, jpeg.length - 2);
        return file.array();
    }

    // The corner of the black quarter once upright, and the size that is then seen.
    @ParameterizedTest
    @CsvSource({"1, 0, 64, 32, left, top", "3, 180, 64, 32, right, bottom",
        "6, 90, 32, 64, right, top", "8, 270, 32, 64, left, bottom"})
    void theViewIsTurnedAsTheTagSays(int orientation, int degrees, int width, int height,
            String horizontal, String vertical) throws Exception {
        for (ByteOrder order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
            byte[] file = oriented(photo(), orientation, order);
            assertEquals(orientation, ExifOrientation.read(file));
            assertEquals(degrees, ExifOrientation.degrees(file));

            CompletableFuture<WritableImage> seen = new CompletableFuture<>();
            Platform.runLater(() -> {
                try {
                    Image image = new Image(new ByteArrayInputStream(file));
                    // JavaFX leaves the pixels as stored.
                    assertEquals(WIDE, image.getWidth());
                    ImageView view = new ImageView(image);
                    view.setRotate(ExifOrientation.degrees(file));
                    // A group takes the size of the turned picture.
                    Group group = new Group(view);
                    new Scene(group);
                    seen.complete(group.snapshot(null, null));
                } catch (Throwable e) {
                    seen.completeExceptionally(e);
                }
            });
            WritableImage upright = seen.get(30, TimeUnit.SECONDS);

            assertEquals(width, upright.getWidth());
            assertEquals(height, upright.getHeight());
            for (String x : new String[] {"left", "right"}) {
                for (String y : new String[] {"top", "bottom"}) {
                    boolean black = upright.getPixelReader().getColor(
                            x.equals("left") ? width / 4 : width * 3 / 4,
                            y.equals("top") ? height / 4 : height * 3 / 4)
                            .getBrightness() < 0.5;
                    assertEquals(x.equals(horizontal) && y.equals(vertical), black,
                            orientation + " " + x + " " + y);
                }
            }
        }
    }

    @Test
    void whatIsNotWellFormedCountsAsUpright() throws Exception {
        byte[] plain = photo();
        assertEquals(1, ExifOrientation.read(plain));
        byte[] turned = oriented(plain, 6, ByteOrder.BIG_ENDIAN);
        // Cut anywhere, or with any byte of the header changed, it never fails.
        for (int length = 0; length < 60; length++) {
            ExifOrientation.read(Arrays.copyOf(turned, length));
        }
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            byte[] broken = Arrays.copyOf(turned, 60);
            broken[2 + random.nextInt(58)] = (byte) random.nextInt(256);
            ExifOrientation.read(broken);
        }
        assertEquals(1, ExifOrientation.read(oriented(plain, 9, ByteOrder.BIG_ENDIAN)));
        assertEquals(1, ExifOrientation.read("%PDF-1.4".getBytes(StandardCharsets.US_ASCII)));
    }
}
