package app.sayab.backup;

import java.io.IOException;

/**
 * A backup could not be created, verified or restored. The messages are fixed Spanish texts, fit
 * to be shown to the user: they never carry data, paths or secrets.
 */
public class BackupException extends IOException {

    private static final long serialVersionUID = 1L;

    BackupException(String message) {
        super(message);
    }

    static BackupException damaged() {
        return new BackupException("El respaldo está dañado o fue alterado.");
    }
}
