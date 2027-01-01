package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.ui.common.Formats;
import app.sayab.ui.common.WindowFit;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** P6-12, P6-13 and P6b-02: the colours of the style sheet and the smallest window. */
class StyleTest {

    private static final Map<String, String> VARIABLES = new HashMap<>();
    private static String css;

    @BeforeAll
    static void read() throws IOException {
        try (InputStream in = StyleTest.class.getResourceAsStream("/sayab.css")) {
            css = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher matcher =
                Pattern.compile("(-sayab-[a-z-]+):\\s*(#[0-9A-Fa-f]{6});").matcher(css);
        while (matcher.find()) {
            VARIABLES.put(matcher.group(1), matcher.group(2));
        }
    }

    private static double luminance(String variable) {
        String hex = VARIABLES.get("-sayab-" + variable);
        assertTrue(hex != null, variable);
        double[] weights = {0.2126, 0.7152, 0.0722};
        double total = 0;
        for (int i = 0; i < 3; i++) {
            double channel = Integer.parseInt(hex.substring(1 + 2 * i, 3 + 2 * i), 16) / 255.0;
            total += weights[i] * (channel <= 0.04045 ? channel / 12.92
                    : Math.pow((channel + 0.055) / 1.055, 2.4));
        }
        return total;
    }

    private static double contrast(String one, String other) {
        double first = luminance(one);
        double second = luminance(other);
        return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
    }

    private static void readable(String text, String background) {
        double ratio = contrast(text, background);
        assertTrue(ratio >= 4.5, text + " on " + background + ": " + ratio);
    }

    @Test
    void p6b02EveryPairOfTextAndBackgroundIsReadable() {
        // Plain text lies on the ivory, on a hovered row and on the column of today.
        for (String text : new String[] {"texto", "texto-secundario", "primario", "acento",
            "error", "estado-pendiente", "estado-realizada", "estado-cancelada",
            "estado-ausente"}) {
            for (String background : new String[] {"fondo", "fila-hover", "columna-hoy"}) {
                readable(text, background);
            }
        }
        readable("placeholder", "fondo");
        readable("fondo", "primario");
        readable("sobre-color", "acento");
        readable("sobre-color", "error");
        for (String state : new String[] {"pendiente", "realizada", "cancelada", "ausente"}) {
            readable("cita-" + state + "-texto", "cita-" + state + "-fondo");
        }
    }

    @Test
    void p6b02TheBorderOfAFieldCanBeSeen() {
        assertTrue(contrast("borde-campo", "fondo") >= 3);
    }

    // Inactive controls are exempt from the 4.5 of WCAG; the design gives them 3.2 (§3).
    @Test
    void p6b02WhatIsNotAvailableYetCanStillBeRead() {
        assertTrue(contrast("desactivado", "fondo") >= 3);
    }

    @Test
    void p6b02NoColourEscapesTheMeasuredVariables() {
        String rules = css.substring(css.indexOf("\n}", css.indexOf(".root {")));
        assertTrue(!Pattern.compile("#[0-9A-Fa-f]{3,8}\\b").matcher(rules).find());
    }

    @Test
    void p612CancelledIsStruckThrough() {
        assertTrue(Pattern.compile("\\.cita-cancelada \\.texto-cita \\.text \\{[^}]*"
                + "-fx-strikethrough: true").matcher(css).find());
        assertTrue(Pattern.compile("\\.estado-cancelada \\{[^}]*-fx-strikethrough: true")
                .matcher(css).find());
    }

    @Test
    void p6bDatesAreShownWithTheMonthInLettersAndTypedInFigures() {
        LocalDate day = LocalDate.of(2026, 8, 10);
        assertEquals("10/AGO/2026", Formats.date(day));
        assertEquals("10/08/2026", Formats.typed(day));
        assertEquals(day, Formats.parseDate("10/8/2026"));
    }

    @Test
    void p613TheSmallestWindowIs1200By640OfUsableScreen() {
        assertEquals(new WindowFit(true, 1280, 832), WindowFit.of(1920, 1040));
        // 1920 x 1080 at 150 %, with the task bar.
        assertEquals(new WindowFit(true, 1280, 672), WindowFit.of(1280, 672));
        assertEquals(new WindowFit(true, 1200, 640), WindowFit.of(1200, 640));
        assertTrue(!WindowFit.of(1199, 720).fits());
        assertTrue(!WindowFit.of(1366, 639).fits());
    }
}
