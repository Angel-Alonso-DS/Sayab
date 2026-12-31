package app.sayab.clinic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.sayab.AppLog;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.Test;

/** P2-09 (atomicity with the audit log) and P2-10 (no clinical text leaves). */
class CrossCuttingTest extends ClinicTestBase {

    private static final String SECRET = "TEXTO-CLINICO-SECRETO";

    private static final Notes.Content CONTENT = new Notes.Content(SECRET, null, null, null,
            null, null, SECRET, null, null, null);

    /** Every operation that writes to the audit log, each one ready to run. */
    private List<Runnable> loggedOperations() {
        Patients patients = clinic.patients();
        Appointments appointments = clinic.appointments();
        Notes notes = clinic.notes();
        long active = patient();
        long incomplete = patients.createIncomplete(SECRET, "555-111-1111").id();
        long archived = patient();
        patients.archive(archived, false);
        long appointment = appointments.schedule(active, at(9, 0));
        appointments.schedule(active, at(11, 0));
        long closed = notes.start(active);
        notes.saveDraft(closed, CONTENT);
        notes.close(closed);
        long draft = notes.start(active);
        notes.saveDraft(draft, CONTENT);
        long addendum = notes.createAddendum(closed);
        notes.saveAddendum(addendum, SECRET);

        return List.of(
                () -> patients.createIncomplete(SECRET, "555"),
                () -> clinic.profile().updateDoctor(
                        new Profile.Doctor(SECRET, "CEDULA-PRUEBA-002")),
                () -> patients.create(data(SECRET, SECRET, "555")),
                () -> patients.complete(incomplete, data(SECRET, SECRET, "555")),
                () -> patients.update(active, data(SECRET, SECRET, "555")),
                () -> patients.archive(active, true),
                () -> patients.unarchive(archived),
                () -> appointments.scheduleWithNewPatient(SECRET, "555", at(14, 0)),
                () -> appointments.reschedule(appointment, at(15, 0)),
                () -> appointments.cancel(appointment),
                () -> notes.close(draft),
                () -> notes.discard(draft),
                () -> notes.annul(closed, SECRET),
                () -> notes.closeAddendum(addendum),
                () -> notes.discardAddendum(addendum));
    }

    @Test
    void p209NothingChangesIfTheAuditRowCannotBeWritten() throws Exception {
        List<Runnable> operations = loggedOperations();
        sql("CREATE TEMP TRIGGER fallo BEFORE INSERT ON main.registro_actividad"
                + " BEGIN SELECT RAISE(ABORT, 'fallo provocado'); END");
        for (Runnable operation : operations) {
            refused(ClinicException.class, operation);
        }
        sql("DROP TRIGGER fallo");
        // Control: without the fault they do run.
        operations.getFirst().run();
    }

    @Test
    void p209NothingIsLoggedIfTheOperationFails() throws Exception {
        long patient = patient();
        long first = clinic.appointments().schedule(patient, at(9, 0));
        clinic.appointments().schedule(patient, at(11, 0));
        // A pending appointment with a note: Java never leaves one, so it is inserted by hand.
        sql("INSERT INTO notas (paciente_id, tipo, cita_id) VALUES (1, 'primera', 2)");
        sql("CREATE TEMP TRIGGER fallo BEFORE UPDATE ON main.citas WHEN old.id = " + first
                + " BEGIN SELECT RAISE(ABORT, 'fallo provocado'); END");

        refused(ClinicException.class, () -> clinic.appointments().cancel(first));
        refused(ClinicException.class, () -> clinic.patients().archive(patient, true));
        sql("DROP TRIGGER fallo");
        // The second appointment fails after the first one was cancelled and logged.
        assertEquals("La cita tiene una nota vigente.", refused(ClinicException.class,
                () -> clinic.patients().archive(patient, true)).getMessage());
    }

    @Test
    void p210NoClinicalTextInExceptionsMessagesOrLogs() throws Exception {
        ByteArrayOutputStream records = new ByteArrayOutputStream();
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        Logger root = Logger.getLogger("");
        Level level = root.getLevel();
        PrintStream out = System.out;
        PrintStream err = System.err;
        StreamHandler capture = new StreamHandler(records, new SimpleFormatter());
        capture.setLevel(Level.ALL);
        root.setLevel(Level.ALL);
        root.addHandler(capture);
        Handler file = AppLog.install(directory.resolve("logs"));
        List<String> seen = new ArrayList<>();
        try (PrintStream stream = new PrintStream(console, true, StandardCharsets.UTF_8)) {
            System.setOut(stream);
            System.setErr(stream);
            List<Runnable> operations = loggedOperations();
            sql("CREATE TEMP TRIGGER fallo BEFORE INSERT ON main.registro_actividad"
                    + " BEGIN SELECT RAISE(ABORT, 'fallo provocado'); END");
            operations.forEach(operation -> fails(operation, seen));
            sql("DROP TRIGGER fallo");
            // Failures with clinical values in the row: CHECK, foreign key and triggers.
            fails(() -> clinic.history().antecedents().add(999, new History.Antecedent(
                    History.Category.PATHOLOGICAL, History.Kind.OTHER, null, SECRET, null)),
                    seen);
            fails(() -> clinic.history().antecedents().add(1, new History.Antecedent(
                    History.Category.FAMILY, null, null, SECRET, null)), seen);
            fails(() -> clinic.appointments().schedule(1, at(9, 0)), seen);
            fails(() -> clinic.notes().saveVitals(2,
                    new Notes.Vitals(SECRET, -1, null, null, null, null, null)), seen);
            // History and reads: they do not write to the audit log.
            History history = clinic.history();
            var allergy = new History.Allergy(SECRET, SECRET, History.Severity.GRAVE);
            long entry = history.allergies().add(1, allergy);
            long newer = history.allergies().replace(entry, allergy);
            fails(() -> history.allergies().replace(entry, allergy), seen);
            history.allergies().withdraw(newer, SECRET);
            fails(() -> history.allergies().withdraw(newer, SECRET), seen);
            history.antecedents().add(1, new History.Antecedent(History.Category.PATHOLOGICAL,
                    History.Kind.CHRONIC, null, SECRET, null));
            history.screenings().add(1,
                    new History.Screening(History.ScreeningType.PAP, TODAY, SECRET));
            history.saveGynecology(1, new History.Gynecology(null, SECRET, null, null, null,
                    null, null, null, SECRET, null, SECRET));
            seen.add(history.allergies().all(1).toString());
            seen.add(history.antecedents().inForce(1).getFirst().value().toString());
            seen.add(history.screenings().inForce(1).getFirst().value().toString());
            seen.add(history.currentGynecology(1).orElseThrow().value().toString());
            seen.add(clinic.patients().search(SECRET, Patients.Filter.ACTIVE, 0, 10)
                    .patients().toString());
            seen.add(clinic.notes().ofPatient(1).toString());
            seen.add(clinic.notes().pendingToClose().toString());
            for (Runnable operation : operations) {
                try {
                    operation.run();
                } catch (ClinicException e) {
                    collect(e, seen);
                }
            }
            seen.add(clinic.patients().find(1).toString());
            seen.add(clinic.patients().find(1).data().toString());
            seen.add(clinic.notes().find(1).toString());
            seen.add(clinic.notes().find(1).content().toString());
            seen.add(clinic.notes().findAddendum(1).toString());
        } finally {
            System.setOut(out);
            System.setErr(err);
            AppLog.uninstall(file);
            root.removeHandler(capture);
            root.setLevel(level);
            capture.close();
        }

        String appLog = Files.readString(directory.resolve("logs").resolve(AppLog.FILE_NAME));
        // Control: the failures did reach the captures.
        assertTrue(appLog.contains("Operation failed"));
        assertTrue(records.toString(StandardCharsets.UTF_8).contains("Operation failed"));
        for (String captured : List.of(appLog, records.toString(StandardCharsets.UTF_8),
                console.toString(StandardCharsets.UTF_8), String.join("\n", seen))) {
            assertFalse(captured.contains(SECRET));
            assertFalse(captured.contains("555-111-1111"));
        }
    }

    private static void fails(Runnable operation, List<String> seen) {
        try {
            operation.run();
        } catch (ClinicException e) {
            collect(e, seen);
            assertNull(e.getCause());
            return;
        }
        throw new AssertionError("The operation did not fail");
    }

    private static void collect(ClinicException error, List<String> seen) {
        seen.add(error.getMessage());
        seen.add(error.toString());
        error.printStackTrace();
    }
}
