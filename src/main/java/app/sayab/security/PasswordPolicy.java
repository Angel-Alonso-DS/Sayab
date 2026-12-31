package app.sayab.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * At least 10 characters, no rules about which, and neither the username, the doctor's name nor
 * a common one (design §4). Comparisons ignore case, accents and spaces at the ends.
 */
final class PasswordPolicy {

    static final int MIN_LENGTH = 10;
    private static final String RESOURCE = "/common-passwords.txt";
    private static final List<String> COMMON = load();

    private PasswordPolicy() {
    }

    static void check(char[] password, String username, String name) {
        if (password == null
                || Character.codePointCount(password, 0, password.length) < MIN_LENGTH) {
            throw new AccessException.NotAccepted(
                    "La contraseña debe tener al menos " + MIN_LENGTH + " caracteres.");
        }
        char[] folded = fold(password);
        try {
            if (same(folded, username) || same(folded, name)) {
                throw new AccessException.NotAccepted(
                        "La contraseña no puede ser igual al usuario ni al nombre.");
            }
            for (String common : COMMON) {
                if (same(folded, common)) {
                    throw new AccessException.NotAccepted(
                            "La contraseña es demasiado común.");
                }
            }
        } finally {
            Arrays.fill(folded, '\0');
        }
    }

    private static boolean same(char[] folded, String other) {
        return Arrays.equals(folded, fold(other.toCharArray()));
    }

    // Character by character, so that the password does not end up in a String.
    private static char[] fold(char[] text) {
        char[] result = new char[text.length * 4];
        int length = 0;
        for (char character : text) {
            String bare = Character.isSurrogate(character) || character < 128
                    ? null : Normalizer.normalize(String.valueOf(character), Normalizer.Form.NFD);
            char base = bare == null ? character : bare.charAt(0);
            if (Character.getType(base) != Character.NON_SPACING_MARK) {
                result[length++] = Character.toLowerCase(base);
            }
        }
        int from = 0;
        while (from < length && Character.isWhitespace(result[from])) {
            from++;
        }
        while (length > from && Character.isWhitespace(result[length - 1])) {
            length--;
        }
        char[] folded = Arrays.copyOfRange(result, from, length);
        Arrays.fill(result, '\0');
        return folded;
    }

    private static List<String> load() {
        try (InputStream in = PasswordPolicy.class.getResourceAsStream(RESOURCE);
                BufferedReader reader = new BufferedReader(
                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().map(line -> line.strip().toLowerCase(Locale.ROOT))
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
