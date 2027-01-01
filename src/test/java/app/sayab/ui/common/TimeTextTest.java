package app.sayab.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class TimeTextTest {

    // One key at a time, as the field does it.
    private static String keys(String keys) {
        String text = "";
        for (char key : keys.toCharArray()) {
            String next = TimeText.typed(text + key);
            text = next == null ? text : next;
        }
        return text;
    }

    @Test
    void theColonComesAfterTwoDigits() {
        assertEquals("0", keys("0"));
        assertEquals("09:", keys("09"));
        assertEquals("09:30", keys("0930"));
        assertEquals("13:45", keys("1345"));
    }

    @Test
    void afterOneDigitThatCannotBeginAnHourOfTwo() {
        assertEquals("9:30", keys("930"));
        assertEquals("8:", keys("8:"));
        assertEquals("9:5", keys("9:5"));
    }

    @Test
    void onlyDigitsAndOneColonGoIn() {
        assertEquals("10:15", keys("1a0 h-15"));
        assertEquals("10:15", keys("10::15"));
        assertEquals("10:15", keys("10159"));
        assertNull(TimeText.typed("diez"));
        assertNull(TimeText.typed("123456"));
    }

    @Test
    void whatIsPastedGetsItsColonToo() {
        assertEquals("09:30", TimeText.typed("0930"));
        assertEquals("9:30", TimeText.typed("930"));
    }

    @Test
    void theShortFormsAreReadInFull() {
        assertEquals(LocalTime.of(9, 0), TimeText.parse("9"));
        assertEquals(LocalTime.of(9, 30), TimeText.parse("930"));
        assertEquals(LocalTime.of(9, 30), TimeText.parse("0930"));
        assertEquals(LocalTime.of(9, 5), TimeText.parse("9:5"));
        assertEquals(LocalTime.of(13, 0), TimeText.parse("13:"));
    }

    @Test
    void theDayGoesFrom0000To2359() {
        assertEquals(LocalTime.MIDNIGHT, TimeText.parse("0000"));
        assertEquals(LocalTime.of(23, 59), TimeText.parse("23:59"));
        // Typed digit by digit, an hour past the day is not turned into another one.
        assertEquals("24:00", keys("2400"));
        for (String wrong : new String[] {"24:00", "12:60", "99", "", ":", "1:2:3", "nueve"}) {
            assertNull(TimeText.parse(wrong), wrong);
        }
    }

    @Test
    void theArrowsMoveTenMinutesWithinTheDay() {
        assertEquals(LocalTime.of(10, 5), TimeText.step(LocalTime.of(9, 55), true));
        assertEquals(LocalTime.of(8, 55), TimeText.step(LocalTime.of(9, 5), false));
        assertEquals(LocalTime.of(23, 55), TimeText.step(LocalTime.of(23, 55), true));
        assertEquals(LocalTime.of(0, 5), TimeText.step(LocalTime.of(0, 5), false));
    }

    @Test
    void whatIsTypedCountsWhenAskedFor() {
        TimeInput input = new TimeInput();
        input.text.set("930");
        assertTrue(input.commit());
        assertEquals(LocalTime.of(9, 30), input.value.get());
        assertEquals("09:30", input.text.get());

        // The same time typed another way is also written in full.
        input.text.set("9:30");
        assertTrue(input.commit());
        assertEquals("09:30", input.text.get());

        input.text.set("25");
        assertFalse(input.commit());
        assertNull(input.value.get());
        assertEquals("25", input.text.get());
        assertEquals(TimeInput.OUT_OF_RANGE, input.error.get());

        input.text.set("2");
        assertNull(input.error.get());
    }
}
