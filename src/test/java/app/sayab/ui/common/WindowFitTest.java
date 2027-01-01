package app.sayab.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The usable areas leave out a Windows task bar of 48 px at 100 %. */
class WindowFitTest {

    // The design is taller than the area: restored, the window takes all of it.
    @Test
    void aScreenOf1366x768At100Percent() {
        assertEquals(new WindowFit(true, 0, 0, 1366, 720, 1200, 640),
                WindowFit.of(0, 0, 1366, 720));
    }

    @Test
    void aScreenOf1920x1080At150Percent() {
        assertEquals(new WindowFit(true, 0, 0, 1280, 672, 1200, 640),
                WindowFit.of(0, 0, 1280, 672));
    }

    @Test
    void aScreenWhereTheDesignFitsRestoresToItCentred() {
        assertEquals(new WindowFit(true, 320, 104, 1280, 832, 1200, 640),
                WindowFit.of(0, 0, 1920, 1040));
        assertEquals(new WindowFit(true, 0, 0, 1280, 832, 1200, 640),
                WindowFit.of(0, 0, 1280, 832));
    }

    @Test
    void aScreenSmallerThanTheMinimumLowersIt() {
        assertEquals(new WindowFit(false, 0, 0, 1024, 552, 1024, 552),
                WindowFit.of(0, 0, 1024, 552));
    }

    // A task bar at the left or at the top moves the usable area.
    @Test
    void theWindowIsCentredInTheUsableArea() {
        assertEquals(new WindowFit(true, 356, 144, 1280, 832, 1200, 640),
                WindowFit.of(72, 40, 1848, 1040));
    }

    @Test
    void p613TheSmallestWindowIs1200By640OfUsableScreen() {
        assertTrue(WindowFit.of(0, 0, 1200, 640).fits());
        assertFalse(WindowFit.of(0, 0, 1199, 720).fits());
        assertFalse(WindowFit.of(0, 0, 1366, 639).fits());
    }
}
