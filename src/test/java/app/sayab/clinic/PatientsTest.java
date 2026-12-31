package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** P2-01 and P2-02: RQ-01 to RQ-06. */
class PatientsTest extends ClinicTestBase {

    private List<String> names(Patients.Page page) {
        return page.patients().stream().map(p -> p.data().givenNames() + " "
                + p.data().paternalSurname()).toList();
    }

    private List<String> search(String text) {
        return names(clinic.patients().search(text, Patients.Filter.ACTIVE, 0, 20));
    }

    @Test
    void p201CreateIncompleteThenComplete() throws Exception {
        long id = clinic.patients().createIncomplete("  Paciente Prueba ", "555-000-0001").id();
        Patients.Patient created = clinic.patients().find(id);
        assertEquals(Patients.State.INCOMPLETE, created.state());
        assertEquals("Paciente Prueba", created.data().givenNames());
        assertEquals(List.of("crear_paciente|paciente|1|-|"), audit());

        clinic.patients().complete(id, new Patients.Data("Paciente", null, "Prueba",
                Patients.Sex.M, LocalDate.of(1980, 2, 2), Patients.BloodGroup.AB_NEGATIVE,
                "555-000-0001", " ", null, null));

        Patients.Patient completed = clinic.patients().find(id);
        assertEquals(Patients.State.ACTIVE, completed.state());
        assertEquals(Patients.BloodGroup.AB_NEGATIVE, completed.data().bloodGroup());
        assertNull(completed.data().curp());
        assertEquals(List.of("crear_paciente|paciente|1|-|",
                "editar_paciente|paciente|1|nombre|",
                "editar_paciente|paciente|1|apellido_materno|",
                "editar_paciente|paciente|1|sexo|",
                "editar_paciente|paciente|1|fecha_nacimiento|",
                "editar_paciente|paciente|1|grupo_sanguineo|",
                "editar_paciente|paciente|1|estado|"), audit());
        refused(ClinicException.NotAllowed.class,
                () -> clinic.patients().complete(id, completed.data()));
    }

    @Test
    void p201MandatoryDataAreRequired() throws Exception {
        refused(ClinicException.MissingData.class,
                () -> clinic.patients().createIncomplete("Paciente", " "));
        refused(ClinicException.MissingData.class,
                () -> clinic.patients().create(data("Paciente", null, "5")));
        long id = patient();
        refused(ClinicException.MissingData.class,
                () -> clinic.patients().update(id, data("Paciente", "Prueba", null)));
    }

    @Test
    void p201EditingLogsOneRowPerChangedFieldWithoutValues() throws Exception {
        long id = patient();
        clinic.patients().update(id, data("Paciente", "Prueba", "555-000-0001"));
        assertEquals(1, audit().size(), "nothing changed, nothing logged");

        clinic.patients().update(id, data("Paciente", "Distinta", "555-000-0009"));

        assertEquals(List.of("editar_paciente|paciente|1|apellido_paterno|",
                "editar_paciente|paciente|1|telefono|"), audit().subList(1, 3));
        assertEquals(List.of(), rows("SELECT * FROM registro_actividad WHERE"
                + " coalesce(campo, '') || accion LIKE '%Distinta%'"));
    }

    @Test
    void p201ArchiveAndUnarchiveReturnToThePreviousState() throws Exception {
        long complete = patient();
        long incomplete = clinic.patients().createIncomplete("Otra Prueba", "555").id();
        for (long id : new long[] {complete, incomplete}) {
            Patients.State previous = clinic.patients().find(id).state();

            clinic.patients().archive(id, false);

            Patients.Patient archived = clinic.patients().find(id);
            assertEquals(Patients.State.ARCHIVED, archived.state());
            assertEquals(previous, archived.beforeArchiving());
            assertEquals(STAMP, archived.archivedAt());
            refused(ClinicException.NotAllowed.class,
                    () -> clinic.patients().archive(id, false));

            clinic.patients().unarchive(id);

            assertEquals(previous, clinic.patients().find(id).state());
            assertNull(clinic.patients().find(id).archivedAt());
            refused(ClinicException.NotAllowed.class, () -> clinic.patients().unarchive(id));
        }
        assertEquals(List.of("archivar_paciente|paciente|1|-|",
                "desarchivar_paciente|paciente|1|-|"), audit().subList(2, 4));
    }

    @Test
    void p201DuplicatesAreReportedNotPrevented() {
        long first = patient();
        Patients.Saved second = clinic.patients()
                .createIncomplete("paciente  PRUEBA", "5550000001");
        assertEquals(List.of(first), second.possibleDuplicates());
        assertEquals(Patients.State.INCOMPLETE, clinic.patients().find(second.id()).state());
        assertEquals(List.of(), clinic.patients()
                .createIncomplete("Paciente Prueba", "555-999-9999").possibleDuplicates());
    }

    @Test
    void p201CurpIsUnique() throws Exception {
        Patients.Data withCurp = new Patients.Data("Paciente", "Prueba", null, Patients.Sex.F,
                TODAY, Patients.BloodGroup.UNKNOWN, "5", "CURP-PRUEBA", null, null);
        clinic.patients().create(withCurp);
        refused(ClinicException.DuplicateCurp.class, () -> clinic.patients().create(withCurp));
    }

    @Test
    void p202PartialSearchIgnoresCaseAndAccents() {
        clinic.patients().create(data("María", "Núñez", "555-000-0101"));
        clinic.patients().create(data("Mario", "Prueba", "555-000-0202"));
        clinic.patients().createIncomplete("Ana", "555-000-0303");

        assertEquals(List.of("María Núñez"), search("maria"));
        assertEquals(List.of("María Núñez"), search("NUNEZ"));
        assertEquals(List.of("María Núñez"), search("nuñ mar"));
        assertEquals(List.of("María Núñez", "Mario Prueba"), search("mar"));
        assertEquals(List.of("Mario Prueba"), search("0202"));
        assertEquals(List.of("Mario Prueba"), search("000 02-02"));
        assertEquals(List.of("Ana null"), search("ana"));
        assertEquals(List.of(), search("%"));
        assertEquals(List.of(), search("mar 0202"));
        assertEquals(3, search("").size());
    }

    @Test
    void p202FilterCountsAndStablePages() {
        for (int i = 0; i < 5; i++) {
            // Same names: only the identifier orders them.
            patient();
        }
        clinic.patients().archive(2, false);

        Patients.Page first = clinic.patients().search("", Patients.Filter.ACTIVE, 0, 3);
        Patients.Page second = clinic.patients().search("", Patients.Filter.ACTIVE, 1, 3);
        assertEquals(List.of(1L, 3L, 4L),
                first.patients().stream().map(Patients.Patient::id).toList());
        assertEquals(List.of(5L),
                second.patients().stream().map(Patients.Patient::id).toList());
        assertEquals(4, second.total());
        assertEquals(1, clinic.patients()
                .search("prueba", Patients.Filter.ARCHIVED, 0, 3).total());
        assertEquals(new Patients.Counts(5, 4, 1), clinic.patients().counts());
    }

    @Test
    void p201ProfileComesBeforeAnythingThatIsLogged() throws Exception {
        sql("DELETE FROM usuario");
        refused(ClinicException.ProfileRequired.class,
                () -> clinic.patients().createIncomplete("Paciente", "5"));
    }

    @Test
    void profileAndSettings() throws Exception {
        assertEquals("Médica Prueba", clinic.profile().doctor().orElseThrow().name());
        clinic.profile().updateDoctor(new Profile.Doctor("Médica Dos", "CEDULA-PRUEBA-001"));
        assertEquals("CEDULA-PRUEBA-001", clinic.profile().doctor().orElseThrow().licence());
        // Saving the same data again is not a change (P3-11).
        clinic.profile().updateDoctor(
                new Profile.Doctor(" Médica Dos ", "CEDULA-PRUEBA-001"));
        assertEquals(List.of("editar_perfil|null|null|-|"), audit());
        refused(ClinicException.NotAllowed.class, () -> clinic.profile()
                .createDoctor(new Profile.Doctor("Otra", "X")));
        refused(ClinicException.MissingData.class, () -> clinic.profile()
                .updateDoctor(new Profile.Doctor(" ", "X")));
        assertEquals(50, clinic.profile().appointmentMinutes());
        clinic.profile().setAppointmentMinutes(30);
        assertEquals(30, clinic.profile().appointmentMinutes());
        refused(ClinicException.MissingData.class,
                () -> clinic.profile().setAppointmentMinutes(0));
    }
}
