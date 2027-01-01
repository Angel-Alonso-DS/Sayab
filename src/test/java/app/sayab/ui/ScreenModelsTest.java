package app.sayab.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.TestData;
import app.sayab.clinic.Appointments;
import app.sayab.clinic.Patients;
import app.sayab.ui.agenda.AgendaModel;
import app.sayab.ui.agenda.DetailModel;
import app.sayab.ui.agenda.ScheduleModel;
import app.sayab.ui.home.HomeModel;
import app.sayab.ui.patients.PatientFormModel;
import app.sayab.ui.patients.PatientFormModel.Field;
import app.sayab.ui.patients.PatientRecordModel;
import app.sayab.ui.patients.PatientsModel;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** P6-08 to P6-11: home, patients and agenda. */
class ScreenModelsTest extends ModelTestBase {

    private static final LocalDateTime TEN = TestData.TODAY.atTime(10, 0);

    @BeforeEach
    void installed() {
        install();
    }

    private long patient(String name, String phone) {
        return onWorker(() -> context.clinic().patients().createIncomplete(name, phone).id());
    }

    private long appointment(long patientId, LocalDateTime start) {
        return onWorker(() -> context.clinic().appointments().schedule(patientId, start));
    }

    private Appointments.Appointment find(long id) {
        return onWorker(() -> context.clinic().appointments().find(id));
    }

    @Test
    void p608HomeShowsTodayNotesToCloseAndNotices() {
        long id = patient("Paciente Prueba", "555-000-0001");
        appointment(id, TEN);
        appointment(id, TEN.plusDays(1));
        onWorker(() -> context.clinic().notes().start(id));

        HomeModel home = new HomeModel(context);
        home.load();
        settle();

        assertEquals(1, home.today.size());
        assertEquals("10:00", home.today.getFirst().time());
        assertEquals(1, home.drafts.size());
        assertTrue(home.notices.isEmpty());

        clock.advance(java.time.Duration.ofDays(5));
        home.load();
        settle();
        assertEquals(1, home.notices.size());
    }

    @Test
    void p609SearchIgnoresAccentsAndPages() {
        for (int i = 0; i < 12; i++) {
            patient("Ángela Prueba " + i, "555-000-00" + (10 + i));
        }
        patient("Bruno Prueba", "555-000-0099");

        PatientsModel list = new PatientsModel(context);
        list.load();
        settle();
        assertEquals(13, list.total.get());
        assertEquals(PatientsModel.PAGE_SIZE, list.rows.size());
        list.next();
        settle();
        assertEquals(3, list.rows.size());

        list.query.set("angela");
        settle();
        assertEquals(0, list.page.get());
        assertEquals(12, list.total.get());
    }

    @Test
    void p609RegistersCompleteAndWarnsOfADuplicateBeforeSaving() {
        AtomicLong saved = new AtomicLong();
        PatientFormModel form = new PatientFormModel(context, saved::set);
        assertFalse(form.dirty());
        form.givenNames.set("Paciente");
        form.paternalSurname.set("Completa");
        form.sex.set(Patients.Sex.F);
        form.birthDate.set(LocalDate.of(1980, 3, 5));
        form.bloodGroup.set(Patients.BloodGroup.UNKNOWN);
        form.phone.set("555-000-0002");
        assertTrue(form.dirty());
        form.save();
        settle();
        assertTrue(saved.get() > 0, form.error.get());
        assertFalse(form.dirty());

        PatientFormModel same = new PatientFormModel(context, saved::set);
        same.complete.set(false);
        same.givenNames.set("Paciente Prueba");
        same.phone.set("555-000-0003");
        same.save();
        settle();
        PatientFormModel duplicate = new PatientFormModel(context, saved::set);
        duplicate.complete.set(false);
        duplicate.givenNames.set("Paciente Prueba");
        duplicate.phone.set("555-000-0003");
        duplicate.save();
        settle();

        assertEquals(1, duplicate.duplicates.size());
        assertEquals(2, onWorker(() -> context.clinic().patients().counts().total()));
        duplicate.saveDespiteDuplicates();
        settle();
        assertEquals(3, onWorker(() -> context.clinic().patients().counts().total()));
    }

    @Test
    void p6b08TheErrorNamesOnlyWhatIsMissing() {
        PatientFormModel form = new PatientFormModel(context, id -> { });
        form.givenNames.set("Paciente");
        form.phone.set("555-000-0002");
        form.paternalSurname.set("Completa");
        form.birth.text.set("5/3/1980");
        form.save();

        assertEquals("Falta: sexo, tipo de sangre.", form.error.get());
        assertEquals(Set.of(Field.SEX, Field.BLOOD_GROUP), form.invalid);
        form.sex.set(Patients.Sex.F);
        assertEquals(Set.of(Field.BLOOD_GROUP), form.invalid);
    }

    @Test
    void p6b08ATypedDateCountsWithoutLeavingTheField() {
        AtomicLong saved = new AtomicLong();
        PatientFormModel form = new PatientFormModel(context, saved::set);
        form.givenNames.set("Paciente");
        form.paternalSurname.set("Fechada");
        form.sex.set(Patients.Sex.F);
        form.bloodGroup.set(Patients.BloodGroup.UNKNOWN);
        form.phone.set("555-000-0002");

        form.birth.text.set("31/02/1980");
        form.save();
        settle();
        assertEquals("La fecha de nacimiento no es válida. Escríbala como dd/mm/aaaa.",
                form.error.get());
        assertEquals(0, saved.get());

        form.birth.text.set("5/3/1980");
        form.save();
        settle();
        long id = saved.get();
        assertEquals(LocalDate.of(1980, 3, 5), onWorker(
                () -> context.clinic().patients().find(id).data().birthDate()));
        assertEquals("05/03/1980", form.birth.text.get());
    }

    @Test
    void p609CompletesThePatientWithIncompleteData() {
        long id = patient("Paciente Prueba", "555-000-0001");
        PatientRecordModel record = new PatientRecordModel(context, id);
        record.load();
        settle();
        AtomicLong saved = new AtomicLong();
        PatientFormModel form = new PatientFormModel(context, record.patient.get(), saved::set);

        assertTrue(form.completing());
        assertEquals("Paciente Prueba", form.givenNames.get());
        assertEquals("555-000-0001", form.phone.get());
        assertFalse(form.dirty());

        form.save();
        settle();
        assertEquals(0, saved.get());
        assertFalse(form.error.get().isEmpty());

        form.paternalSurname.set("Completa");
        form.sex.set(Patients.Sex.F);
        form.birthDate.set(LocalDate.of(1980, 3, 5));
        form.bloodGroup.set(Patients.BloodGroup.UNKNOWN);
        assertTrue(form.dirty());
        form.save();
        settle();

        assertTrue(form.duplicates.isEmpty());
        assertEquals(id, saved.get(), form.error.get());
        assertFalse(form.dirty());
        record.load();
        settle();
        assertEquals(Patients.State.ACTIVE, record.patient.get().state());
        assertEquals("Completa", record.patient.get().data().paternalSurname());
        assertEquals(1, onWorker(() -> context.clinic().patients().counts().total()));
    }

    @Test
    void p609TheSummaryArchivesAndUnarchives() {
        long id = patient("Paciente Prueba", "555-000-0001");
        long visit = appointment(id, TEN);
        PatientRecordModel record = new PatientRecordModel(context, id);
        record.load();
        settle();
        assertEquals(1, record.pendingAppointments.size());

        record.archive(true);
        settle();
        assertEquals(Patients.State.ARCHIVED, record.patient.get().state());
        assertEquals(Appointments.Status.CANCELLED, find(visit).status());

        record.unarchive();
        settle();
        assertEquals(Patients.State.INCOMPLETE, record.patient.get().state());
    }

    @Test
    void p610TheWeekStartsOnMondayAndMoves() {
        long id = patient("Paciente Prueba", "555-000-0001");
        appointment(id, TEN);
        appointment(id, TEN.plusWeeks(1));
        AgendaModel agenda = new AgendaModel(context);
        agenda.load();
        settle();

        assertEquals(LocalDate.of(2026, 12, 21), agenda.shown.get().grid().firstDay());
        assertEquals(1, agenda.shown.get().grid().blocks().size());
        agenda.next();
        settle();
        assertEquals(LocalDate.of(2026, 12, 28), agenda.shown.get().grid().firstDay());
        assertEquals(1, agenda.shown.get().grid().blocks().size());
        agenda.today();
        settle();
        agenda.weekly.set(false);
        settle();
        assertEquals(1, agenda.shown.get().grid().days());
        assertEquals(TestData.TODAY, agenda.shown.get().grid().firstDay());
    }

    @Test
    void p611SchedulesForANewPatientAndRefusesAnOccupiedTime() {
        AtomicInteger done = new AtomicInteger();
        ScheduleModel first = new ScheduleModel(context, TEN, done::incrementAndGet);
        first.newPatient.set(true);
        first.name.set("Paciente Nueva");
        first.phone.set("555-000-0005");
        first.save();
        settle();
        assertEquals(1, done.get(), first.error.get());

        long other = patient("Otro Paciente", "555-000-0006");
        ScheduleModel second = new ScheduleModel(context, TEN.plusMinutes(30),
                done::incrementAndGet);
        second.query.set("Otro");
        settle();
        second.selected.set(second.matches.getFirst());
        second.save();
        settle();

        assertEquals(1, done.get());
        assertFalse(second.error.get().isEmpty());
        assertTrue(second.dirty());
        assertTrue(onWorker(() -> context.clinic().appointments().pendingOf(other).isEmpty()));
    }

    @Test
    void p611ReschedulesCancelsAndMarks() {
        long id = patient("Paciente Prueba", "555-000-0001");
        long first = appointment(id, TEN);
        long second = appointment(id, TEN.plusHours(1));
        long third = appointment(id, TEN.plusHours(2));
        AtomicInteger changes = new AtomicInteger();

        DetailModel detail = new DetailModel(context, first, changes::incrementAndGet);
        detail.load();
        settle();
        assertFalse(detail.edited());
        detail.time.set(LocalTime.of(11, 0));
        assertTrue(detail.edited());
        detail.reschedule();
        settle();
        assertEquals(0, changes.get());
        assertFalse(detail.error.get().isEmpty());
        assertEquals(TEN, find(first).start());

        detail.time.set(LocalTime.of(8, 0));
        detail.reschedule();
        settle();
        assertEquals(TestData.TODAY.atTime(8, 0), find(first).start());
        detail.cancel();
        settle();
        assertEquals(Appointments.Status.CANCELLED, find(first).status());

        new DetailModel(context, second, changes::incrementAndGet).markMissed();
        new DetailModel(context, third, changes::incrementAndGet).markDone();
        settle();
        assertEquals(Appointments.Status.MISSED, find(second).status());
        assertEquals(Appointments.Status.DONE, find(third).status());
        assertEquals(4, changes.get());
    }
}
