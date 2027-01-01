package app.sayab.ui.common;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

class FontsTest {

    @Test
    void p6b01TheBundledFontsLoad() {
        assumeTrue(Fonts.FILES.stream()
                .anyMatch(name -> Fonts.class.getResource(Fonts.resource(name)) != null),
                "The font files of the design are not in the repository yet");
        assertTrue(Fonts.load());
    }
}
