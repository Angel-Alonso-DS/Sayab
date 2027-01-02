package app.sayab.perf;

import app.sayab.backup.DataFolders;
import app.sayab.clinic.Clinic;
import app.sayab.clinic.History;
import app.sayab.clinic.Notes;
import app.sayab.clinic.Patients;
import app.sayab.clinic.Profile;
import app.sayab.db.Database;
import app.sayab.documents.Documents;
import app.sayab.security.Access;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Fills an installation with made-up records of a consulting room, through the services of the
 * application (P7). The yearly volume is an assumption, to be adjusted with V3-5.
 *
 * <pre>
 * data      ROOT YEARS        a new installation with that much history
 * documents ROOT COUNT        attaches COUNT more files of 0.5 to 2.5 MB of random bytes
 * </pre>
 */
public final class VolumeData {

    public static final String USER = "usuaria";
    public static final String PASSWORD = "frase de prueba uno";
    public static final ZoneId ZONE = ZoneOffset.ofHours(-6);
    /** "Today" of the generated data: a Wednesday. */
    public static final LocalDate TODAY = LocalDate.of(2027, 1, 6);

    private static final int NEW_PATIENTS = 600;
    private static final int PER_DAY = 20;
    private static final int WORKING_WEEKS = 48;
    private static final int MINUTES = 30;
    // Of each appointment: 4 300 of 4 800 a year end in a closed note.
    private static final double WITH_NOTE = 4300.0 / 4800;

    private static final String[] SYLLABLES = {"za", "ru", "mel", "kol", "ta", "vi", "ner",
        "bu", "sal", "dri", "fo", "gan", "lu", "pe", "xi", "mon"};
    private static final String[] WORDS = {"paciente", "ficticio", "refiere", "dato",
        "inventado", "de", "prueba", "sin", "cambios", "desde", "la", "visita", "anterior",
        "control", "valor", "dentro", "del", "rango", "se", "indica", "seguimiento", "en",
        "cuatro", "semanas", "texto", "sintético", "evolución", "estable", "según", "lo"};

    /** A clock that the generator moves. */
    public static final class MovableClock extends Clock {

        private Instant now;

        public MovableClock(LocalDateTime local) {
            set(local);
        }

        public void set(LocalDateTime local) {
            now = local.atZone(ZONE).toInstant();
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZONE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    private final Random random = new Random(7);
    private final MovableClock clock = new MovableClock(TODAY.atTime(8, 0));
    private final List<Long> patients = new ArrayList<>();
    private int registered;

    public static DataFolders folders(Path root) {
        return DataFolders.resolve(Map.of("SAYAB_HOME", root.toString()), "Linux", root);
    }

    public static void main(String[] args) throws Exception {
        long start = System.nanoTime();
        Path root = Path.of(args[1]);
        VolumeData generator = new VolumeData();
        if (args[0].equals("data")) {
            generator.records(folders(root), Integer.parseInt(args[2]));
        } else {
            generator.documents(root, Integer.parseInt(args[2]));
        }
        System.out.printf("%s done in %.0f s%n", args[0], (System.nanoTime() - start) / 1e9);
    }

    private void records(DataFolders folders, int years) throws Exception {
        LocalDate monday = TODAY.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate first = monday.minusWeeks(52L * years);
        Files.createDirectories(folders.data());
        clock.set(first.atTime(7, 0));
        byte[] key;
        Access.FirstStart start = new Access(folders.data(), clock).prepareFirstStart(
                new Profile.Doctor("Médica Prueba", "CEDULA-PRUEBA-000"), USER,
                PASSWORD.toCharArray());
        try (Session session = start.commit(); OpenedKeys keys = session.keys()) {
            key = keys.databaseKey();
        }
        try (Database database =
                Database.open(folders.data().resolve(Database.FILE_NAME), key)) {
            try (Statement statement = database.connection().createStatement()) {
                // Only while generating: one write to the disk per operation takes hours.
                statement.execute("PRAGMA synchronous = OFF");
                statement.execute("UPDATE configuracion SET duracion_cita_min = " + MINUTES);
            }
            Clinic clinic = new Clinic(database, clock);
            for (int week = 0; week < 52 * years; week++) {
                // Four weeks a year without consultations.
                if (week % 13 != 12) {
                    week(clinic, first.plusWeeks(week), first.plusWeeks(week + 1));
                }
            }
            // This week up to yesterday, today and the two that follow, to be attended.
            for (LocalDate day = monday; day.isBefore(monday.plusWeeks(3));
                    day = day.plusDays(1)) {
                if (day.getDayOfWeek().getValue() <= 5) {
                    day(clinic, day, day.isBefore(TODAY));
                }
            }
            clock.set(TODAY.atTime(8, 0));
            for (int i = 0; i < patients.size(); i += 20) {
                clinic.patients().archive(patients.get(i), true);
            }
            for (int i = 1; i <= 3; i++) {
                clinic.notes().start(patients.get(patients.size() - i));
            }
        }
    }

    private void week(Clinic clinic, LocalDate monday, LocalDate next) {
        for (LocalDate day = monday; day.isBefore(monday.plusDays(5)); day = day.plusDays(1)) {
            day(clinic, day, true);
        }
    }

    private void day(Clinic clinic, LocalDate day, boolean attended) {
        clock.set(day.atTime(7, 30));
        // 600 a year over 240 working days; none for the appointments still to come.
        List<Long> today = new ArrayList<>();
        if (attended) {
            registered += NEW_PATIENTS;
            while (registered >= 5 * WORKING_WEEKS) {
                registered -= 5 * WORKING_WEEKS;
                long id = patient(clinic, day);
                patients.add(id);
                today.add(id);
            }
        }
        List<Long> appointments = new ArrayList<>();
        for (int slot = 0; slot < PER_DAY; slot++) {
            long id = slot < today.size() ? today.get(slot)
                    : patients.get(random.nextInt(patients.size()));
            appointments.add(clinic.appointments().schedule(id,
                    day.atTime(LocalTime.of(8, 0).plusMinutes((long) MINUTES * slot))));
        }
        if (!attended) {
            return;
        }
        for (int slot = 0; slot < PER_DAY; slot++) {
            long appointment = appointments.get(slot);
            clock.set(day.atTime(8, 20).plusMinutes((long) MINUTES * slot));
            double chance = random.nextDouble();
            if (chance < WITH_NOTE) {
                note(clinic, appointment);
            } else if (chance < WITH_NOTE + 0.04) {
                clinic.appointments().markMissed(appointment);
            } else if (chance < WITH_NOTE + 0.09) {
                clinic.appointments().cancel(appointment);
            } else {
                clinic.appointments().markDone(appointment);
            }
        }
    }

    private long patient(Clinic clinic, LocalDate day) {
        boolean female = random.nextInt(5) < 3;
        LocalDate birth = day.minusYears(5 + random.nextInt(75)).minusDays(random.nextInt(365));
        long id = clinic.patients().create(new Patients.Data(name(2), name(3), name(3),
                female ? Patients.Sex.F : Patients.Sex.M, birth,
                Patients.BloodGroup.values()[random.nextInt(9)],
                String.format("555-%03d-%04d", random.nextInt(1000), random.nextInt(10000)),
                null, null, "Calle Ficticia " + random.nextInt(900))).id();
        History history = clinic.history();
        history.antecedents().add(id, new History.Antecedent(History.Category.FAMILY, null,
                "Madre", text(120), null));
        history.antecedents().add(id, new History.Antecedent(History.Category.PATHOLOGICAL,
                History.Kind.CHRONIC, null, text(120), null));
        history.antecedents().add(id, new History.Antecedent(
                History.Category.NON_PATHOLOGICAL, History.Kind.DIET, null, text(120), null));
        if (random.nextInt(10) < 3) {
            history.allergies().add(id, new History.Allergy("Sustancia " + name(2), text(40),
                    History.Severity.LEVE));
        }
        if (female) {
            history.saveGynecology(id, new History.Gynecology(12, "regulares",
                    day.minusDays(10), 20, 1, 1, 0, 0, "ninguno", 1, null));
            if (random.nextBoolean()) {
                history.screenings().add(id, new History.Screening(History.ScreeningType.PAP,
                        day.minusMonths(3), text(40)));
            }
        }
        return id;
    }

    private void note(Clinic clinic, long appointment) {
        Notes notes = clinic.notes();
        long id = notes.startFromAppointment(appointment);
        boolean first = notes.find(id).type() == Notes.Type.FIRST;
        notes.saveDraft(id, new Notes.Content(text(100), first ? text(200) : null,
                first ? text(200) : null, text(first ? 200 : 500), text(400), text(200),
                text(150), text(250), text(200), text(100)));
        if (random.nextInt(10) < 8) {
            notes.saveVitals(id, new Notes.Vitals("120/80", 60 + random.nextInt(40),
                    12 + random.nextInt(8), 36.5, 97, 50 + random.nextInt(50) * 1.0, 165.0));
        }
        notes.close(id);
        if (random.nextInt(50) == 0) {
            long addendum = notes.createAddendum(id);
            notes.saveAddendum(addendum, text(300));
            notes.closeAddendum(addendum);
        }
    }

    private String name(int syllables) {
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < syllables; i++) {
            name.append(SYLLABLES[random.nextInt(SYLLABLES.length)]);
        }
        name.setCharAt(0, Character.toUpperCase(name.charAt(0)));
        return name.toString();
    }

    private String text(int length) {
        StringBuilder text = new StringBuilder();
        while (text.length() < length) {
            text.append(WORDS[random.nextInt(WORDS.length)]).append(' ');
        }
        return text.substring(0, length);
    }

    private void documents(Path root, int count) throws Exception {
        DataFolders folders = folders(root);
        Path source = Files.createTempFile(root, "origen-", ".pdf");
        clock.set(TODAY.atTime(8, 0));
        try (Session session = new Access(folders.data(), clock)
                .login(USER, PASSWORD.toCharArray())) {
            Documents documents = Documents.open(session, folders);
            long patientCount = session.clinic().patients().counts().total();
            byte[] magic = "%PDF-".getBytes(StandardCharsets.US_ASCII);
            for (int i = 0; i < count; i++) {
                byte[] content = new byte[500_000 + random.nextInt(2_000_001)];
                random.nextBytes(content);
                System.arraycopy(magic, 0, content, 0, magic.length);
                Files.write(source, content);
                documents.attach(source, 1 + random.nextInt((int) patientCount));
            }
        } catch (IOException e) {
            throw new IOException("Documents not generated", e);
        } finally {
            Files.delete(source);
        }
    }
}
