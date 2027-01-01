package app.sayab.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.stream.Collectors;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** P6b-01: the fonts and the icons of the design come with the application. */
class FontsTest {

    @Test
    void p6b01TheBundledFontsLoadAndHaveTheirBold() {
        Fonts.load();

        assertEquals("Baloo 2", Font.font("Baloo 2", 14).getFamily());
        assertEquals("Baloo 2 Bold",
                Font.font("Baloo 2", FontWeight.BOLD, 14).getName());
        assertEquals("Baloo 2 Medium", Font.font("Baloo 2 Medium", 14).getFamily());
        assertEquals("Nunito Bold", Font.font("Nunito", FontWeight.BOLD, 14).getName());
        assertEquals("Nunito ExtraBold", Font.font("Nunito ExtraBold", 14).getFamily());
    }

    @Test
    void p6b01EveryFontFileIsInThePackage() {
        assertEquals(List.of(), Fonts.load(Fonts.FILES));
    }

    @Test
    void p6b01AMissingFontIsLoggedAndNothingFails(@TempDir Path logs) throws IOException {
        List<String> missing = Fonts.load(List.of("Nunito-Bold", "NoSuchFont"));
        assertEquals(List.of("NoSuchFont"), missing);

        Handler log = AppLog.install(logs);
        try {
            Fonts.logMissing(missing);
        } finally {
            AppLog.uninstall(log);
        }
        assertTrue(Files.readString(logs.resolve(AppLog.FILE_NAME))
                .contains("Font not loaded: NoSuchFont.ttf"));
    }

    // Times, phones and dates line up in columns only if every digit is as wide as the others.
    @Test
    void p6b01TheDigitsOfBalooAreAllAsWide() {
        for (String name : List.of("Baloo2-Regular", "Baloo2-Medium", "Baloo2-Bold")) {
            Font font = Font.loadFont(getClass().getResourceAsStream("/fonts/" + name + ".ttf"),
                    100);
            Set<Double> widths = "0123456789".chars()
                    .mapToObj(digit -> {
                        Text text = new Text(Character.toString(digit).repeat(10));
                        text.setFont(font);
                        return text.getLayoutBounds().getWidth();
                    })
                    .collect(Collectors.toSet());
            assertEquals(1, widths.size(), name + " " + widths);
        }
    }

    @Test
    void p6b01TheLicencesComeWithWhatTheyCover() {
        for (String licence : new String[] {"/fonts/OFL-Nunito.txt", "/fonts/OFL-Baloo2.txt",
            "/icons/LICENSE-Apache-2.0.txt"}) {
            assertNotNull(getClass().getResource(licence), licence);
        }
    }

    @Test
    void p6bEveryIconOfTheMenuHasItsOfficialFile() {
        for (String name : List.of(Icons.HOME, Icons.PATIENTS, Icons.AGENDA, Icons.PROFILE,
                Icons.SETTINGS, Icons.LOGOUT, Icons.MISSED)) {
            assertFalse(Icons.path(name).isBlank(), name);
        }
    }
}
