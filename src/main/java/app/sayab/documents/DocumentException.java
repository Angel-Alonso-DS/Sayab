package app.sayab.documents;

/**
 * A document could not be attached or read. The messages are fixed Spanish texts, fit to be
 * shown to the user: they never carry names, paths, contents or secrets.
 */
public class DocumentException extends Exception {

    private static final long serialVersionUID = 1L;

    DocumentException(String message) {
        super(message);
    }

    static DocumentException damaged() {
        return new DocumentException("El documento está dañado o fue alterado.");
    }
}
