package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** P2-04 and P2-06: RQ-09 to RQ-13, RQ-24, RQ-43, D-025 and D-026. */
class NotesTest extends ClinicTestBase {

    private static final Notes.Content CONTENT = new Notes.Content("Motivo ficticio", null, null,
            null, null, null, "Diagnóstico ficticio", null, "", null);

    private Notes notes() {
        return clinic.notes();
    }

    private long closedNote(long patient) {
        long id = notes().start(patient);
        notes().saveDraft(id, CONTENT);
        notes().close(id);
        return id;
    }

    @Test
    void p204TypeIsAssignedAutomatically() {
        long patient = patient();
        long first = notes().start(patient);
        assertEquals(Notes.Type.FIRST, notes().find(first).type());
        assertEquals(Notes.Type.SUBSEQUENT, notes().find(notes().start(patient)).type());
        notes().discard(first);
        long again = notes().start(patient);
        assertEquals(Notes.Type.FIRST, notes().find(again).type());
        notes().saveDraft(again, CONTENT);
        notes().close(again);
        notes().annul(again, "Motivo de prueba");
        assertEquals(Notes.Type.FIRST, notes().find(notes().start(patient)).type());
    }

    @Test
    void p204StartingFromAnAppointmentMarksItDone() throws Exception {
        long patient = patient();
        long appointment = clinic.appointments().schedule(patient, at(9, 0));

        long note = notes().startFromAppointment(appointment);

        assertEquals(appointment, notes().find(note).appointmentId());
        assertEquals(Appointments.Status.DONE,
                clinic.appointments().find(appointment).status());
        refused(ClinicException.NotAllowed.class,
                () -> notes().startFromAppointment(appointment));
        // After discarding it, the done appointment takes another note.
        notes().discard(note);
        notes().startFromAppointment(appointment);
        for (Appointments.Status status : List.of(Appointments.Status.CANCELLED,
                Appointments.Status.MISSED)) {
            long other = clinic.appointments().schedule(patient, at(
                    12 + status.ordinal() * 2, 0));
            if (status == Appointments.Status.CANCELLED) {
                clinic.appointments().cancel(other);
            } else {
                clinic.appointments().markMissed(other);
            }
            refused(ClinicException.NotAllowed.class,
                    () -> notes().startFromAppointment(other));
        }
    }

    @Test
    void p204NeitherNoteNorStatusChangeIfTheNoteFails() throws Exception {
        long appointment = clinic.appointments().schedule(patient(), at(9, 0));
        sql("CREATE TEMP TRIGGER fallo BEFORE INSERT ON main.notas"
                + " BEGIN SELECT RAISE(ABORT, 'fallo provocado'); END");

        refused(ClinicException.NotAllowed.class,
                () -> notes().startFromAppointment(appointment));
    }

    @Test
    void p204DraftCloseDiscardAnnulAndList() throws Exception {
        long patient = patient();
        long id = notes().start(patient);
        notes().saveDraft(id, CONTENT);
        notes().saveVitals(id, new Notes.Vitals("120/80", 70, null, 36.5, 98, 70.0, 170.0));
        notes().saveVitals(id, new Notes.Vitals("110/70", 72, null, null, null, 71.0, 170.0));

        Notes.Note draft = notes().find(id);
        assertEquals(CONTENT, draft.content());
        assertEquals("110/70", draft.vitals().bloodPressure());
        assertNull(draft.vitals().temperature());
        assertEquals(STAMP, draft.createdAt());

        notes().close(id);

        Notes.Note closed = notes().find(id);
        assertEquals(Notes.State.CLOSED, closed.state());
        assertEquals("Médica Prueba", closed.signerName());
        assertEquals("CEDULA-PRUEBA-000", closed.signerLicence());
        assertEquals(STAMP, closed.closedAt());
        assertTrue(closed.hash().matches("v1:[0-9a-f]{64}"));
        assertTrue(notes().verify(id));
        refused(ClinicException.NotAllowed.class, () -> notes().saveDraft(id, CONTENT));
        refused(ClinicException.NotAllowed.class,
                () -> notes().saveVitals(id, draft.vitals()));
        refused(ClinicException.NotAllowed.class, () -> notes().close(id));
        refused(ClinicException.NotAllowed.class, () -> notes().discard(id));

        refused(ClinicException.MissingData.class, () -> notes().annul(id, "  "));
        notes().annul(id, "Motivo de prueba");
        assertEquals("Motivo de prueba", notes().find(id).annulmentReason());
        assertTrue(notes().verify(id), "annulling does not alter what was signed");
        refused(ClinicException.NotAllowed.class, () -> notes().annul(id, "Otro"));

        long discarded = notes().start(patient);
        notes().saveDraft(discarded, CONTENT);
        notes().discard(discarded);
        assertEquals(CONTENT, notes().find(discarded).content());
        assertEquals(List.of(id),
                notes().ofPatient(patient).stream().map(Notes.Note::id).toList());
        assertEquals(List.of("cerrar_nota|nota|1|-|", "anular_nota|nota|1|-|",
                "descartar_nota|nota|2|-|"), audit().subList(1, audit().size()));
    }

    @Test
    void p204ClosingNeedsContentAndCompleteRegistration() throws Exception {
        long empty = notes().start(patient());
        assertEquals("No se puede cerrar una nota vacía.",
                refused(ClinicException.MissingData.class, () -> notes().close(empty))
                        .getMessage());
        long incomplete = clinic.patients().createIncomplete("Otra Prueba", "555").id();
        long note = notes().start(incomplete);
        notes().saveDraft(note, CONTENT);
        assertEquals("Falta completar el alta del paciente.",
                refused(ClinicException.MissingData.class, () -> notes().close(note))
                        .getMessage());
    }

    @Test
    void p204SubsequentNotesHaveNoFirstNoteSections() throws Exception {
        long patient = patient();
        notes().start(patient);
        long subsequent = notes().start(patient);
        refused(ClinicException.NotAllowed.class, () -> notes().saveDraft(subsequent,
                new Notes.Content(null, "x", null, null, null, null, null, null, null, null)));
        refused(ClinicException.MissingData.class, () -> notes().saveVitals(subsequent,
                new Notes.Vitals(null, null, null, Double.NaN, null, null, null)));
        refused(ClinicException.NotAllowed.class, () -> notes().saveVitals(subsequent,
                new Notes.Vitals(null, null, null, null, 101, null, null)));
    }

    @Test
    void p204PendingToClose() {
        long patient = patient();
        long closed = closedNote(patient);
        long addendum = notes().createAddendum(closed);
        long draft = notes().start(patient);
        notes().discard(notes().start(patient));

        assertEquals(List.of(
                new Notes.Pending(Notes.Kind.NOTE, draft, draft, patient, STAMP),
                new Notes.Pending(Notes.Kind.ADDENDUM, addendum, closed, patient, STAMP)),
                notes().pendingToClose());
    }

    @Test
    void p204ArchivedPatientsGetNoNewNotes() throws Exception {
        long patient = patient();
        long appointment = clinic.appointments().schedule(patient, at(9, 0));
        clinic.patients().archive(patient, false);

        refused(ClinicException.NotAllowed.class, () -> notes().start(patient));
        refused(ClinicException.NotAllowed.class,
                () -> notes().startFromAppointment(appointment));
    }

    @Test
    void p206ArchivedPatientsCanStillGetAddenda() {
        long patient = patient();
        long closed = closedNote(patient);
        clinic.patients().archive(patient, false);

        long addendum = notes().createAddendum(closed);
        notes().saveAddendum(addendum, "Aclaración ficticia");
        notes().closeAddendum(addendum);

        assertEquals(Notes.State.CLOSED, notes().findAddendum(addendum).state());
        assertTrue(notes().verifyAddendum(addendum));
        assertEquals(Patients.State.ARCHIVED, clinic.patients().find(patient).state());
    }

    @Test
    void p204ExistingDraftsOfAnArchivedPatientAreSavedAndClosed() {
        long patient = patient();
        long closed = closedNote(patient);
        long addendum = notes().createAddendum(closed);
        long draft = notes().start(patient);
        clinic.patients().archive(patient, false);

        notes().saveDraft(draft, CONTENT);
        notes().saveVitals(draft, new Notes.Vitals(null, 70, null, null, null, null, null));
        notes().close(draft);
        notes().saveAddendum(addendum, "Aclaración ficticia");
        notes().closeAddendum(addendum);

        assertEquals(Notes.State.CLOSED, notes().find(draft).state());
        assertEquals(Notes.State.CLOSED, notes().findAddendum(addendum).state());
    }

    @Test
    void p206Addenda() throws Exception {
        long patient = patient();
        long draftNote = notes().start(patient);
        refused(ClinicException.NotAllowed.class, () -> notes().createAddendum(draftNote));
        notes().discard(draftNote);
        refused(ClinicException.NotAllowed.class, () -> notes().createAddendum(draftNote));
        long note = closedNote(patient);
        long addendum = notes().createAddendum(note);
        refused(ClinicException.MissingData.class, () -> notes().closeAddendum(addendum));
        notes().saveAddendum(addendum, "Aclaración ficticia");

        notes().closeAddendum(addendum);

        Notes.Addendum closed = notes().findAddendum(addendum);
        assertEquals("Médica Prueba", closed.signerName());
        assertTrue(notes().verifyAddendum(addendum));
        refused(ClinicException.NotAllowed.class,
                () -> notes().saveAddendum(addendum, "otra"));
        refused(ClinicException.NotAllowed.class, () -> notes().discardAddendum(addendum));

        long discarded = notes().createAddendum(note);
        notes().discardAddendum(discarded);
        assertEquals(List.of(addendum),
                notes().addendaOf(note).stream().map(Notes.Addendum::id).toList());

        // A draft written before the annulment can only be discarded.
        long late = notes().createAddendum(note);
        notes().saveAddendum(late, "x");
        notes().annul(note, "Motivo de prueba");
        refused(ClinicException.NotAllowed.class, () -> notes().closeAddendum(late));
        refused(ClinicException.NotAllowed.class, () -> notes().createAddendum(note));
        notes().discardAddendum(late);
        assertTrue(audit().contains("cerrar_aclaratoria|aclaratoria|1|-|"));
        assertTrue(audit().contains("descartar_aclaratoria|aclaratoria|2|-|"));
    }
}
