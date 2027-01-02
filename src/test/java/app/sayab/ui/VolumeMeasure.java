package app.sayab.ui;

import app.sayab.backup.Backups;
import app.sayab.backup.DataFolders;
import app.sayab.backup.Restore;
import app.sayab.clinic.BackupLog;
import app.sayab.db.Database;
import app.sayab.documents.Documents;
import app.sayab.documents.IntegrityCheck;
import app.sayab.perf.VolumeData;
import app.sayab.security.OpenedKeys;
import app.sayab.security.Session;
import app.sayab.ui.agenda.AgendaModel;
import app.sayab.ui.home.HomeModel;
import app.sayab.ui.patients.PatientsModel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * P7 measurement over the data of {@link VolumeData}, through the services and view models,
 * without a window. Arguments: the root of the installation; {@code screens} for the timings of
 * the screens, {@code backup WORK folder|local} for a backup and its restoration, or
 * {@code read FILE} to attach that file and time how long it takes to decrypt it.
 */
public final class VolumeMeasure {

    private static final int TIMES = 7;

    private static final BlockingQueue<Runnable> QUEUE = new LinkedBlockingQueue<>();
    private static Worker worker;

    private VolumeMeasure() {
    }

    @FunctionalInterface
    private interface Task {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        DataFolders folders = VolumeData.folders(Path.of(args[0]));
        VolumeData.MovableClock clock =
                new VolumeData.MovableClock(VolumeData.TODAY.atTime(9, 0));
        worker = new Worker(QUEUE::add);
        AppContext context = new AppContext(worker, folders, clock);
        // Also after a failure: the thread of the worker would keep the process alive.
        try {
            run(context, folders, clock, args);
        } finally {
            worker.close();
        }
    }

    private static void run(AppContext context, DataFolders folders,
            VolumeData.MovableClock clock, String[] args) throws Exception {
        if (args[1].equals("screens")) {
            screens(context, folders);
        } else if (args[1].equals("read")) {
            read(context, folders, Path.of(args[2]));
        } else {
            backup(context, folders, clock, Path.of(args[2]), args[3].equals("folder"));
        }
        if (context.hasSession()) {
            context.session().close();
        }
    }

    private static Session login(AppContext context) {
        return context.access().login(VolumeData.USER, VolumeData.PASSWORD.toCharArray());
    }

    private static void screens(AppContext context, DataFolders folders) throws Exception {
        Path file = folders.data().resolve(Database.FILE_NAME);
        report("db.bytes", Files.size(file));
        // The first login of the process, as when the application starts.
        time("login", 5, () -> login(context).close());
        byte[] key;
        try (Session session = login(context); OpenedKeys keys = session.keys()) {
            key = keys.databaseKey();
        }
        time("db.open", TIMES, () -> Database.open(file, key).close());
        context.session(login(context));

        String full = text(context, "SELECT nombre || ' ' || apellido_paterno FROM pacientes"
                + " WHERE id = 1000 OR id = (SELECT max(id) / 2 FROM pacientes)"
                + " ORDER BY id LIMIT 1", key, file);
        String phone = text(context, "SELECT telefono FROM pacientes WHERE id ="
                + " (SELECT max(id) / 3 FROM pacientes)", key, file);
        for (String table : List.of("pacientes", "citas", "notas", "antecedentes",
                "signos_vitales", "registro_actividad", "documentos")) {
            report("rows." + table,
                    Long.parseLong(text(context, "SELECT count(*) FROM " + table, key, file)));
        }

        PatientsModel patients = new PatientsModel(context);
        time("patients.list+counts", TIMES, () -> {
            patients.load();
            settle();
        });
        search(patients, "patients.search.name", full);
        search(patients, "patients.search.phone", phone);
        search(patients, "patients.search.letter", "a");
        search(patients, "patients.search.none", "nadie asi");
        time("patients.counts", TIMES,
                () -> onWorker(() -> context.clinic().patients().counts()));

        AgendaModel agenda = new AgendaModel(context);
        time("agenda.week", TIMES, () -> {
            agenda.load();
            settle();
        });
        for (String query : List.of(full, "za", "a")) {
            time("agenda.search." + (query.equals(full) ? "name" : query), TIMES, () -> {
                agenda.query.set("");
                agenda.query.set(query);
                settle();
            });
        }

        HomeModel home = new HomeModel(context);
        time("home.all", TIMES, () -> {
            home.load();
            settle();
        });
        time("home.recent", TIMES,
                () -> onWorker(() -> context.clinic().patients().recent(5)));
        time("home.drafts", TIMES,
                () -> onWorker(() -> context.clinic().notes().pendingToClose()));
        time("home.overdue", TIMES, () -> onWorker(() -> context.backups().overdue()));
        time("home.documents", 3,
                () -> onWorker(() -> context.backups().missingOrDamagedDocuments()));
        // After the last appointment there is, so that it can be run again on the same data.
        LocalDate free = LocalDate.parse(
                text(context, "SELECT date(max(inicio), '+1 day') FROM citas", key, file));
        int[] day = {0};
        time("schedule.new", TIMES, () -> onWorker(() -> context.clinic().appointments()
                .schedule(2, free.plusDays(day[0]++).atTime(8, 0))));
        time("patient.record.notes", TIMES,
                () -> onWorker(() -> context.clinic().notes().ofPatient(2)));
    }

    private static void search(PatientsModel model, String label, String query)
            throws Exception {
        time(label, TIMES, () -> {
            model.query.set("");
            settle();
            long from = System.nanoTime();
            model.query.set(query);
            settle();
            last = System.nanoTime() - from;
        });
    }

    private static long last;

    private static void backup(AppContext context, DataFolders folders,
            VolumeData.MovableClock clock, Path work, boolean chosen) throws Exception {
        context.session(login(context));
        Backups backups = new Backups(context.session(), folders, clock);
        onWorker(() -> {
            if (chosen) {
                backups.chooseFolder(work.resolve("onedrive"));
            } else {
                context.session().clinic().backups().setFolder(null);
            }
            return null;
        });
        clock.set(VolumeData.TODAY.atTime(18, 0));
        Backups.Result[] made = new Backups.Result[1];
        long from = System.nanoTime();
        made[0] = onWorker(() -> backups.create(BackupLog.Kind.MANUAL));
        seconds("backup.create." + (chosen ? "folder+local" : "local"), from);
        report("backup.bytes", made[0].size());
        report("backup.missing", made[0].missingOrDamaged());
        report("data.bytes", size(folders.data()));
        Path file = made[0].folderFile().or(made[0]::localFile).orElseThrow();
        // A later one, with the documents already in the folder.
        clock.set(VolumeData.TODAY.plusDays(1).atTime(18, 0));
        from = System.nanoTime();
        made[0] = onWorker(() -> backups.create(BackupLog.Kind.MANUAL));
        seconds("backup.again", from);
        if (chosen) {
            report("folder.bytes", size(work.resolve("onedrive")));
        }
        from = System.nanoTime();
        var expected = onWorker(() -> context.session().clinic().documentLog().expected());
        var keys = onWorker(() -> context.session().keys());
        IntegrityCheck.start(folders, expected, keys, context.clock()).await();
        seconds("backup.documentCheck("
                + onWorker(backups::missingOrDamagedDocuments) + ")", from);

        Path root = work.resolve("restaurado");
        Restore restore = new Restore(VolumeData.folders(root), clock);
        from = System.nanoTime();
        try (Restore.Prepared prepared =
                restore.withPassword(file, VolumeData.PASSWORD.toCharArray())) {
            seconds("restore.verify+documents(" + prepared.missing().size() + ")", from);
            from = System.nanoTime();
            prepared.commit();
            seconds("restore.commit", from);
        }
        report("restored.bytes", size(VolumeData.folders(root).data()));
    }

    private static void read(AppContext context, DataFolders folders, Path source)
            throws Exception {
        context.session(login(context));
        Documents documents = onWorker(() -> Documents.open(context.session(), folders));
        long id = onWorker(() -> documents.attach(source, 1));
        time("document.read." + Files.size(source), TIMES,
                () -> onWorker(() -> documents.read(id)));
    }

    private static <T> T onWorker(java.util.concurrent.Callable<T> task) {
        List<T> result = new ArrayList<>(1);
        Throwable[] failure = new Throwable[1];
        worker.run(task, result::add, error -> failure[0] = error);
        settle();
        if (failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
        return result.get(0);
    }

    private static void settle() {
        long limit = System.nanoTime() + Duration.ofMinutes(30).toNanos();
        while (worker.busy() || !QUEUE.isEmpty()) {
            try {
                Runnable next = QUEUE.poll(1, TimeUnit.MILLISECONDS);
                if (next != null) {
                    next.run();
                }
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            if (System.nanoTime() > limit) {
                throw new IllegalStateException("The worker did not finish");
            }
        }
    }

    private static String text(AppContext context, String sql, byte[] key, Path file)
            throws Exception {
        try (Database database = Database.open(file, key);
                Statement statement = database.connection().createStatement();
                ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

    // The first time and the median of all of them, in milliseconds.
    private static void time(String label, int times, Task task) throws Exception {
        double[] taken = new double[times];
        for (int i = 0; i < times; i++) {
            last = 0;
            long from = System.nanoTime();
            task.run();
            taken[i] = (last == 0 ? System.nanoTime() - from : last) / 1e6;
        }
        double first = taken[0];
        Arrays.sort(taken);
        System.out.printf("%s first=%.1f median=%.1f ms%n", label, first, taken[times / 2]);
    }

    private static void seconds(String label, long from) {
        System.out.printf("%s %.1f s%n", label, (System.nanoTime() - from) / 1e9);
    }

    private static void report(String label, long value) {
        System.out.println(label + " " + value);
    }

    private static long size(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).mapToLong(file -> file.toFile().length())
                    .sum();
        }
    }
}
