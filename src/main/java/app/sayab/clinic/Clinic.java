package app.sayab.clinic;

import app.sayab.db.Database;
import java.time.Clock;

/** The clinical operations over an open database. */
public final class Clinic {

    private final Profile profile;
    private final Patients patients;
    private final Appointments appointments;
    private final Notes notes;
    private final History history;
    private final Account account;
    private final BackupLog backups;
    private final DocumentLog documents;

    /** The clock sets the record timestamps and what "today" is. */
    public Clinic(Database database, Clock clock) {
        Store store = new Store(database, clock);
        profile = new Profile(store);
        patients = new Patients(store);
        appointments = new Appointments(store, patients);
        notes = new Notes(store, patients);
        history = new History(store);
        account = new Account(store, profile);
        backups = new BackupLog(store);
        documents = new DocumentLog(store);
    }

    public Profile profile() {
        return profile;
    }

    public Patients patients() {
        return patients;
    }

    public Appointments appointments() {
        return appointments;
    }

    public Notes notes() {
        return notes;
    }

    public History history() {
        return history;
    }

    public Account account() {
        return account;
    }

    /** The rows of the documents; their files are handled by {@code app.sayab.documents}. */
    public DocumentLog documentLog() {
        return documents;
    }

    public BackupLog backups() {
        return backups;
    }
}
