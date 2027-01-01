package app.sayab.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class DateTextTest {

    private static final Clock IN_2026 =
            Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC);

    // One key at a time, as the field does it.
    private static String keys(String keys) {
        String text = "";
        for (char key : keys.toCharArray()) {
            String next = DateText.typed(text + key);
            text = next == null ? text : next;
        }
        return text;
    }

    @Test
    void theBarsComeAfterTheDayAndTheMonth() {
        assertEquals("01/01/2027", keys("01012027"));
        assertEquals("0", keys("0"));
        assertEquals("01/", keys("01"));
        assertEquals("01/0", keys("010"));
        assertEquals("31/12/1990", keys("31121990"));
    }

    @Test
    void afterOneDigitWhenNoOtherFits() {
        assertEquals("4/", keys("4"));
        assertEquals("5/3/1980", keys("531980"));
        assertEquals("1", keys("1"));
        assertEquals("10/2/", keys("102"));
        // Nothing typed is moved to where it would fit.
        assertEquals("32/", keys("32"));
    }

    @Test
    void barsTypedByHandAreTaken() {
        assertEquals("1/1/27", keys("1/1/27"));
        assertEquals("01/01/2027", keys("01/01/2027"));
        assertEquals("01/01/2027", DateText.typed("01/01/2027"));
        assertEquals("01/01/2027", DateText.typed("01012027"));
    }

    @Test
    void onlyDigitsAndTwoBarsGoIn() {
        assertEquals("01/01/2027", keys("0a1-01.2027/9x"));
        assertNull(DateText.typed("/"));
        assertNull(DateText.typed("ayer"));
    }

    @Test
    void februaryAndLeapYears() {
        assertEquals(LocalDate.of(2028, 2, 29), DateText.parse("29/02/2028", 99));
        assertEquals(LocalDate.of(2000, 2, 29), DateText.parse("29/2/2000", 99));
        assertEquals(LocalDate.of(2024, 2, 29), DateText.parse("29/2/24", 99));
        assertNull(DateText.parse("29/02/2027", 99));
        assertNull(DateText.parse("29/02/2100", 99));
        assertNull(DateText.parse("31/04/2027", 99));
        assertNull(DateText.parse("1/13/2027", 99));
        assertNull(DateText.parse("1/1/227", 99));
        assertNull(DateText.parse("1/1/", 99));
    }

    @Test
    void twoDigitsOfAYearInTheDateOfABirth() {
        DateInput birth = DateInput.past(IN_2026);
        assertEquals(LocalDate.of(2026, 1, 1), birth.parse("1/1/26"));
        assertEquals(LocalDate.of(1927, 1, 1), birth.parse("1/1/27"));
        assertEquals(LocalDate.of(2005, 1, 1), birth.parse("1/1/05"));
        // 29 of February of 00 is of 2000, a leap year; of 1900 it would be none.
        assertEquals(LocalDate.of(2000, 2, 29), birth.parse("29/2/00"));
    }

    @Test
    void twoDigitsOfAYearInTheDateOfAnAppointment() {
        DateInput day = DateInput.ahead();
        day.text.set("1/1/27");
        assertTrue(day.commit());
        assertEquals(LocalDate.of(2027, 1, 1), day.value.get());
        assertEquals("01/01/2027", day.text.get());

        day.text.set("30/2/27");
        assertFalse(day.commit());
        assertNull(day.value.get());
        assertEquals("30/2/27", day.text.get());
    }
}
