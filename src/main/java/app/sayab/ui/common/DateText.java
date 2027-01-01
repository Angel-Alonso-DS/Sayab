package app.sayab.ui.common;

import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What is typed as a date: how it looks while typed and what it stands for. */
public final class DateText {

    private static final Pattern SHORT_YEAR = Pattern.compile("(\\d{1,2}/\\d{1,2}/)(\\d{2})");

    private static final Pattern WHOLE =
            Pattern.compile("\\d{1,2}/\\d{1,2}/(\\d{2}|\\d{4})");

    private DateText() {
    }

    /**
     * The field after something is added to it: the text with its bars, or null if what was added
     * does not go. A bar comes after the day and after the month once no other digit fits there:
     * after two digits, or after one that cannot begin a number of two (4 to 9 for a day, 2 to 9
     * for a month). What is seen is what is read.
     */
    public static String typed(String proposed) {
        StringBuilder shown = new StringBuilder();
        int part = 0;
        int digits = 0;
        for (char key : proposed.toCharArray()) {
            if (key == '/') {
                if (digits > 0 && part < 2) {
                    shown.append('/');
                    part++;
                    digits = 0;
                } else if (digits > 0 || shown.isEmpty()) {
                    return null;
                }
                // Otherwise the bar typed is the one already put in.
            } else if (key >= '0' && key <= '9' && digits < (part == 2 ? 4 : 2)) {
                shown.append(key);
                digits++;
                if (part < 2 && (digits == 2 || key >= (part == 0 ? '4' : '2'))) {
                    shown.append('/');
                    part++;
                    digits = 0;
                }
            } else {
                return null;
            }
        }
        return shown.toString();
    }

    /** What to say of a text that is in the field and is no date. */
    public static String problem(String text) {
        return WHOLE.matcher(text.strip()).matches()
                ? "Esa fecha no existe." : "Escriba una fecha como dd/mm/aaaa.";
    }

    /**
     * The date a text stands for, as 1/1/2027 or 1/1/27; null if it is none. A year of two digits
     * is of this century, unless it is over {@code latest}: then it is of the one before.
     */
    public static LocalDate parse(String text, int latest) {
        if (text == null) {
            return null;
        }
        Matcher brief = SHORT_YEAR.matcher(text.strip());
        if (!brief.matches()) {
            return Formats.parseDate(text);
        }
        int year = Integer.parseInt(brief.group(2));
        return Formats.parseDate(brief.group(1) + ((year > latest ? 1900 : 2000) + year));
    }
}
