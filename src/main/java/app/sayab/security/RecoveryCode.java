package app.sayab.security;

import java.util.Arrays;

/** 25 characters of Crockford Base32, about 125 bits, shown in 5 groups of 5 (design §5). */
final class RecoveryCode {

    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int LENGTH = 25;
    private static final int GROUP = 5;

    private RecoveryCode() {
    }

    /** A new code with its hyphens, as it is shown. */
    static char[] generate() {
        char[] code = new char[LENGTH + LENGTH / GROUP - 1];
        for (int i = 0; i < code.length; i++) {
            code[i] = i % (GROUP + 1) == GROUP ? '-'
                    : ALPHABET.charAt(Crypto.randomIndex(ALPHABET.length()));
        }
        return code;
    }

    /**
     * The 25 characters of a typed code: any case, hyphens and spaces ignored, I and L read as
     * 1 and O as 0. Null if it cannot be a code.
     */
    static char[] normalize(char[] typed) {
        char[] code = new char[LENGTH];
        int length = 0;
        for (char character : typed) {
            if (character == '-' || Character.isWhitespace(character)
                    || Character.isSpaceChar(character)) {
                continue;
            }
            char upper = Character.toUpperCase(character);
            char read = switch (upper) {
                case 'I', 'L' -> '1';
                case 'O' -> '0';
                default -> upper;
            };
            if (length == LENGTH || ALPHABET.indexOf(read) < 0) {
                Arrays.fill(code, '\0');
                return null;
            }
            code[length++] = read;
        }
        if (length < LENGTH) {
            Arrays.fill(code, '\0');
            return null;
        }
        return code;
    }
}
