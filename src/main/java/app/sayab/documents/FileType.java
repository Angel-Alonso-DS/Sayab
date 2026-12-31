package app.sayab.documents;

import java.util.Arrays;
import java.util.Optional;

/** The accepted kinds of document, told by how the content begins (RQ-26). */
enum FileType {

    PDF("application/pdf", '%', 'P', 'D', 'F', '-'),
    JPEG("image/jpeg", 0xFF, 0xD8, 0xFF),
    PNG("image/png", 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n');

    final String mimeType;
    private final byte[] signature;

    FileType(String mimeType, int... signature) {
        this.mimeType = mimeType;
        this.signature = new byte[signature.length];
        for (int i = 0; i < signature.length; i++) {
            this.signature[i] = (byte) signature[i];
        }
    }

    static Optional<FileType> of(byte[] content) {
        for (FileType type : values()) {
            int length = type.signature.length;
            if (content.length >= length
                    && Arrays.equals(content, 0, length, type.signature, 0, length)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
