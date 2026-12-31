package app.sayab.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HexFormat;
import org.junit.jupiter.api.Test;

/** P3-10: the test vectors for HKDF-SHA256 of RFC 5869, appendix A. */
class CryptoTest {

    private static final HexFormat HEX = HexFormat.of();

    private static void check(String ikm, String salt, String info, String expected) {
        assertEquals(expected, HEX.formatHex(Crypto.hkdf(HEX.parseHex(ikm), HEX.parseHex(salt),
                HEX.parseHex(info), expected.length() / 2)));
    }

    private static String range(int from, int to) {
        StringBuilder hex = new StringBuilder();
        for (int i = from; i <= to; i++) {
            hex.append("%02x".formatted(i));
        }
        return hex.toString();
    }

    @Test
    void p310Case1() {
        check("0b".repeat(22), range(0x00, 0x0c), range(0xf0, 0xf9),
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"
                        + "34007208d5b887185865");
    }

    @Test
    void p310Case2LongInputs() {
        check(range(0x00, 0x4f), range(0x60, 0xaf), range(0xb0, 0xff),
                "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c"
                        + "59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71"
                        + "cc30c58179ec3e87c14c01d5c1f3434f1d87");
    }

    @Test
    void p310Case3NoSaltNorInfo() {
        check("0b".repeat(22), "", "",
                "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d"
                        + "9d201395faa4b61a96c8");
    }
}
