package app.sayab.ui;

import app.sayab.backup.Backups;
import app.sayab.backup.DataFolders;
import app.sayab.clinic.Clinic;
import app.sayab.security.Access;
import app.sayab.security.Session;
import java.time.Clock;

/** What the view models share. Only the tasks of the worker may use the session. */
public final class AppContext {

    private final Worker worker;
    private final DataFolders folders;
    private final Clock clock;
    private final Access access;
    private volatile Session session;

    public AppContext(Worker worker, DataFolders folders, Clock clock) {
        this.worker = worker;
        this.folders = folders;
        this.clock = clock;
        this.access = new Access(folders.data(), clock);
    }

    public Worker worker() {
        return worker;
    }

    public DataFolders folders() {
        return folders;
    }

    public Clock clock() {
        return clock;
    }

    public Access access() {
        return access;
    }

    public Session session() {
        Session current = session;
        if (current == null) {
            throw new IllegalStateException("No session");
        }
        return current;
    }

    boolean hasSession() {
        return session != null;
    }

    void session(Session current) {
        this.session = current;
    }

    public Clinic clinic() {
        return session().clinic();
    }

    public Backups backups() {
        return new Backups(session(), folders, clock);
    }
}
