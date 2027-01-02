package app.sayab.documents;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * The EXIF orientation of a JPEG, which cameras write instead of turning the pixels and JavaFX
 * does not apply. Only that one tag is read. The mirrored orientations (2, 4, 5, 7), which
 * cameras do not produce, count as not turned.
 */
public final class ExifOrientation {

    private static final byte[] EXIF = "Exif\0\0".getBytes(StandardCharsets.US_ASCII);
    private static final int TAG = 0x0112;
    private static final int SHORT = 3;

    private ExifOrientation() {
    }

    /** How far to turn the picture clockwise to see it upright: 0, 90, 180 or 270. */
    public static int degrees(byte[] content) {
        return switch (read(content)) {
            case 3 -> 180;
            case 6 -> 90;
            case 8 -> 270;
            default -> 0;
        };
    }

    /** The tag, from 1 to 8; 1, upright, if there is none or the file is not well formed. */
    public static int read(byte[] content) {
        ByteBuffer file = ByteBuffer.wrap(content);
        if (file.remaining() < 4 || (file.getShort() & 0xffff) != 0xffd8) {
            return 1;
        }
        // Segments: a marker, then a length that counts itself and the data.
        while (file.remaining() >= 4) {
            int marker = file.getShort() & 0xffff;
            // The picture itself starts at FFDA: the metadata is all before it.
            if (marker >>> 8 != 0xff || marker == 0xffda) {
                return 1;
            }
            int length = (file.getShort() & 0xffff) - 2;
            if (length < 0 || length > file.remaining()) {
                return 1;
            }
            int start = file.position();
            if (marker == 0xffe1 && length > EXIF.length && Arrays.equals(content, start,
                    start + EXIF.length, EXIF, 0, EXIF.length)) {
                return tiff(ByteBuffer.wrap(content, start + EXIF.length,
                        length - EXIF.length).slice());
            }
            file.position(start + length);
        }
        return 1;
    }

    // A TIFF header (byte order, 42, where the first directory is) and its 12-byte entries.
    private static int tiff(ByteBuffer data) {
        if (data.limit() < 8) {
            return 1;
        }
        int order = data.getShort(0) & 0xffff;
        if (order != 0x4949 && order != 0x4d4d) {
            return 1;
        }
        data.order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = data.getInt(4);
        if (data.getShort(2) != 42 || directory < 8 || directory > data.limit() - 2) {
            return 1;
        }
        int entries = data.getShort(directory) & 0xffff;
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + i * 12;
            if (entry > data.limit() - 12) {
                return 1;
            }
            if ((data.getShort(entry) & 0xffff) == TAG && data.getShort(entry + 2) == SHORT) {
                int value = data.getShort(entry + 8) & 0xffff;
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }
}
