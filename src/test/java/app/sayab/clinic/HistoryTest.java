package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** P2-07 and P2-08: RQ-14 to RQ-19. */
class HistoryTest extends ClinicTestBase {

    private <T> void lifecycle(History.Register<T> register, T first, T second)
            throws Exception {
        long patient = 1;
        long original = register.add(patient, first);
        long replacement = register.replace(original, second);
        long other = register.add(patient, first);

        List<History.Entry<T>> inForce = register.inForce(patient);
        assertEquals(List.of(replacement, other),
                inForce.stream().map(History.Entry::id).toList());
        assertEquals(second, inForce.getFirst().value());
        assertEquals(original, inForce.getFirst().replacesId());
        assertNull(inForce.getLast().replacesId());
        refused(ClinicException.NotAllowed.class, () -> register.replace(original, second));
        refused(ClinicException.NotAllowed.class, () -> register.withdraw(original, "x"));
        refused(ClinicException.MissingData.class, () -> register.withdraw(other, " "));

        register.withdraw(other, "Motivo de prueba");

        refused(ClinicException.NotAllowed.class, () -> register.withdraw(other, "x"));
        assertEquals(1, register.inForce(patient).size());
        History.Entry<T> withdrawn = register.all(patient).getLast();
        assertEquals("Motivo de prueba", withdrawn.withdrawalReason());
        assertEquals(STAMP, withdrawn.withdrawnAt());
        assertEquals(3, register.all(patient).size());
    }

    @Test
    void p207Antecedents() throws Exception {
        patient();
        lifecycle(clinic.history().antecedents(),
                new History.Antecedent(History.Category.PATHOLOGICAL, History.Kind.SURGICAL,
                        null, "Antecedente ficticio", LocalDate.of(2000, 1, 1)),
                new History.Antecedent(History.Category.FAMILY, null, "madre",
                        "Antecedente ficticio", null));
        refused(ClinicException.NotAllowed.class, () -> clinic.history().antecedents().add(1,
                new History.Antecedent(History.Category.FAMILY, null, null, "x", null)));
    }

    @Test
    void p207Allergies() throws Exception {
        patient();
        lifecycle(clinic.history().allergies(),
                new History.Allergy("Sustancia ficticia", null, History.Severity.GRAVE),
                new History.Allergy("Sustancia ficticia", "Reacción ficticia", null));
    }

    @Test
    void p207Screenings() throws Exception {
        patient();
        lifecycle(clinic.history().screenings(),
                new History.Screening(History.ScreeningType.PAP, TODAY, "Resultado ficticio"),
                new History.Screening(History.ScreeningType.MASTOGRAFIA, TODAY, "Otro"));
    }

    @Test
    void p207GynecologyKeepsEveryVersion() {
        long patient = patient();
        assertEquals(Optional.empty(), clinic.history().currentGynecology(patient));
        History.Gynecology first = new History.Gynecology(
                null, null, null, null, null, null, null, null, null, null, null);
        History.Gynecology second = new History.Gynecology(12, "regulares", TODAY, 20, 2, 1, 1,
                0, "ninguno", 1, "ninguna");
        clinic.history().saveGynecology(patient, first);
        clinic.history().saveGynecology(patient, second);

        assertEquals(second,
                clinic.history().currentGynecology(patient).orElseThrow().value());
        assertEquals(List.of(first, second), clinic.history().gynecologyHistory(patient)
                .stream().map(History.Snapshot::value).toList());
    }

    @Test
    void p208BodyMassIndex() {
        assertEquals(Optional.of(new BigDecimal("24.2")), bmi(70.0, 170.0));
        // 25.05 exactly: half rounds up.
        assertEquals(Optional.of(new BigDecimal("25.1")), bmi(100.2, 200.0));
        assertEquals(Optional.empty(), bmi(null, 170.0));
        assertEquals(Optional.empty(), bmi(70.0, null));
    }

    private static Optional<BigDecimal> bmi(Double weight, Double height) {
        return new Notes.Vitals(null, null, null, null, null, weight, height).bmi();
    }
}
