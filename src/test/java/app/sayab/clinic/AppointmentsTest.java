package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** P2-03: RQ-20 to RQ-25, and archiving with pending appointments (§5.2). */
class AppointmentsTest extends ClinicTestBase {

    private Appointments appointments() {
        return clinic.appointments();
    }

    private static List<Long> ids(List<Appointments.Appointment> list) {
        return list.stream().map(Appointments.Appointment::id).toList();
    }

    @Test
    void p203ScheduleRescheduleAndStates() throws Exception {
        long patient = patient();
        long id = appointments().schedule(patient, at(9, 0));
        assertEquals(at(9, 50), appointments().find(id).end());

        appointments().reschedule(id, at(9, 30));
        appointments().reschedule(id, at(9, 30));
        assertEquals(at(9, 30), appointments().find(id).start());
        assertEquals(List.of("reprogramar_cita|cita|1|-|"), audit().subList(1, audit().size()));

        appointments().cancel(id);
        assertEquals(Appointments.Status.CANCELLED, appointments().find(id).status());
        long missed = appointments().schedule(patient, at(9, 30));
        appointments().markMissed(missed);
        long done = appointments().schedule(patient, at(11, 0));
        appointments().markDone(done);
        assertEquals(Appointments.Status.MISSED, appointments().find(missed).status());
        assertEquals(Appointments.Status.DONE, appointments().find(done).status());

        for (long closed : new long[] {id, missed, done}) {
            refused(ClinicException.NotAllowed.class, () -> appointments().cancel(closed));
            refused(ClinicException.NotAllowed.class, () -> appointments().markDone(closed));
            refused(ClinicException.NotAllowed.class, () -> appointments().markMissed(closed));
            refused(ClinicException.NotAllowed.class,
                    () -> appointments().reschedule(closed, at(15, 0)));
        }
        refused(ClinicException.NotFound.class, () -> appointments().cancel(99));
    }

    @Test
    void p203OverlapIsSlotTaken() throws Exception {
        long patient = patient();
        appointments().schedule(patient, at(9, 0));
        long other = appointments().schedule(patient, at(10, 0));

        assertEquals("Horario ocupado.", refused(ClinicException.SlotTaken.class,
                () -> appointments().schedule(patient, at(9, 49))).getMessage());
        refused(ClinicException.SlotTaken.class,
                () -> appointments().reschedule(other, at(9, 10)));
        // Neither the patient nor the appointment.
        refused(ClinicException.SlotTaken.class, () -> appointments()
                .scheduleWithNewPatient("Nueva Prueba", "555", at(9, 0)));
    }

    @Test
    void p203ScheduleWithNewPatient() throws Exception {
        Appointments.Scheduled scheduled = appointments()
                .scheduleWithNewPatient("Nueva Prueba", "555-000-0009", at(12, 0));
        assertEquals(scheduled.patient().id(),
                appointments().find(scheduled.appointmentId()).patientId());
        assertEquals(Patients.State.INCOMPLETE,
                clinic.patients().find(scheduled.patient().id()).state());
        assertEquals(List.of("crear_paciente|paciente|1|-|"), audit());
    }

    @Test
    void p203DayWeekAndToday() {
        long patient = patient();
        long monday = appointments().schedule(patient, TODAY.minusDays(2).atTime(9, 0));
        long late = appointments().schedule(patient, at(23, 0));
        long early = appointments().schedule(patient, at(8, 0));
        long sunday = appointments().schedule(patient, TODAY.plusDays(4).atTime(23, 59));
        appointments().schedule(patient, TODAY.plusDays(5).atTime(9, 0));

        assertEquals(List.of(early, late), ids(appointments().today()));
        assertEquals(List.of(monday), ids(appointments().onDay(TODAY.minusDays(2))));
        assertEquals(List.of(monday, early, late, sunday), ids(appointments().inWeek(TODAY)));
    }

    @Test
    void p201ArchivingCancelsPendingAppointmentsOnlyIfAsked() throws Exception {
        long keeps = patient();
        long kept = appointments().schedule(keeps, at(9, 0));
        long loses = patient();
        long done = appointments().schedule(loses, at(10, 0));
        appointments().markDone(done);
        long past = appointments().schedule(loses, TODAY.minusDays(1).atTime(9, 0));
        long future = appointments().schedule(loses, TODAY.plusDays(1).atTime(9, 0));
        assertEquals(List.of(past, future), ids(appointments().pendingOf(loses)));

        clinic.patients().archive(keeps, false);
        clinic.patients().archive(loses, true);

        assertEquals(Appointments.Status.PENDING, appointments().find(kept).status());
        assertEquals(Appointments.Status.DONE, appointments().find(done).status());
        assertEquals(List.of(), appointments().pendingOf(loses));
        assertEquals(List.of("archivar_paciente|paciente|1|-|", "cancelar_cita|cita|3|-|",
                "cancelar_cita|cita|4|-|", "archivar_paciente|paciente|2|-|"),
                audit().subList(2, audit().size()));
    }

    @Test
    void p203NothingIsScheduledForAnArchivedPatient() throws Exception {
        long patient = patient();
        long pending = appointments().schedule(patient, at(9, 0));
        clinic.patients().archive(patient, false);

        refused(ClinicException.NotAllowed.class,
                () -> appointments().schedule(patient, at(12, 0)));
        refused(ClinicException.NotAllowed.class,
                () -> appointments().reschedule(pending, at(12, 0)));
        // A pending appointment that was kept can still be closed.
        appointments().cancel(pending);
    }
}
