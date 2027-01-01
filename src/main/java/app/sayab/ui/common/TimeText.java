package app.sayab.ui.common;

import java.time.LocalTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What is typed as a time of the day: how it looks while typed and what it stands for. */
public final class TimeText {

    private static final Pattern TYPED = Pattern.compile("\\d{1,2}:\\d{0,2}");
    private static final Pattern DIGITS = Pattern.compile("\\d{0,4}");
    private static final Pattern READ =
            Pattern.compile("(\\d{1,2}):(\\d{0,2})|(\\d{1,2})|(\\d{1,2})(\\d{2})");
    private static final int STEP = 10;

    private TimeText() {
    }

    /**
     * The field after something is added to it: the text with its colon, or null if what was added
     * does not go. The colon comes after two digits, or after one that cannot begin an hour of
     * two, so that what is seen is what is read: 930 shows as 9:30.
     */
    public static String typed(String proposed) {
        if (proposed.contains(":")) {
            return TYPED.matcher(proposed).matches() ? proposed : null;
        }
        if (!DIGITS.matcher(proposed).matches()) {
            return null;
        }
        if (proposed.length() < 2) {
            return proposed;
        }
        int hour = proposed.length() < 4 && proposed.charAt(0) > '2' ? 1 : 2;
        if (proposed.length() - hour > 2) {
            return null;
        }
        return proposed.substring(0, hour) + ":" + proposed.substring(hour);
    }

    /** The time a text stands for, as 9, 930, 0930 or 9:5; null if it is none. */
    public static LocalTime parse(String text) {
        Matcher read = READ.matcher(text.strip());
        if (!read.matches()) {
            return null;
        }
        int hour;
        int minute;
        if (read.group(1) != null) {
            hour = Integer.parseInt(read.group(1));
            minute = read.group(2).isEmpty() ? 0 : Integer.parseInt(read.group(2));
        } else if (read.group(3) != null) {
            hour = Integer.parseInt(read.group(3));
            minute = 0;
        } else {
            hour = Integer.parseInt(read.group(4));
            minute = Integer.parseInt(read.group(5));
        }
        return hour < 24 && minute < 60 ? LocalTime.of(hour, minute) : null;
    }

    /** Ten minutes later or earlier; the same time if that would leave the day. */
    public static LocalTime step(LocalTime from, boolean later) {
        LocalTime moved = from.plusMinutes(later ? STEP : -STEP);
        return moved.isAfter(from) == later ? moved : from;
    }
}
