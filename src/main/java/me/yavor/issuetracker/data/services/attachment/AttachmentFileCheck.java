package me.yavor.issuetracker.data.services.attachment;

import me.yavor.issuetracker.data.enums.FileKind;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.technical.UnknownTechnicalException;
import me.yavor.issuetracker.utils.general.FileSniffer;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Decides whether an upload may be attached to an issue: the type must be on the allow-list (no SVG, no HTML), the
 * bytes must really be what the type says, and the file must be neither empty nor larger than 10 MB. Mirrors
 * {@code checkAttachmentFile} in the frontend (src/utils/attachments.ts), which refuses the same files earlier.
 */
final class AttachmentFileCheck {
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final int MAX_NAME_LENGTH = 255;
    private static final String FIELD = "file";

    /** Each allowed type with the kind of bytes it must have. */
    private static final Map<String, FileKind> ALLOWED = Map.ofEntries(
            Map.entry("image/png", FileKind.PNG),
            Map.entry("image/jpeg", FileKind.JPEG),
            Map.entry("image/gif", FileKind.GIF),
            Map.entry("image/webp", FileKind.WEBP),
            Map.entry("application/pdf", FileKind.PDF),
            Map.entry("application/zip", FileKind.ZIP),
            Map.entry("application/vnd.openxmlformats-officedocument.wordprocessingml.document", FileKind.ZIP),
            Map.entry("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", FileKind.ZIP),
            Map.entry("application/vnd.openxmlformats-officedocument.presentationml.presentation", FileKind.ZIP),
            Map.entry("application/msword", FileKind.OLE),
            Map.entry("application/vnd.ms-excel", FileKind.OLE),
            Map.entry("application/vnd.ms-powerpoint", FileKind.OLE),
            Map.entry("text/plain", FileKind.TEXT),
            Map.entry("text/csv", FileKind.TEXT));
    /** The types that may be placed in the description (the same as the check constraint on attachments). */
    private static final Set<String> PICTURE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");

    private AttachmentFileCheck() {
    }

    /**
     * @param inline true for a picture that goes into the description: only images are allowed then
     * @throws InvalidInputException (field "file") when the upload is refused
     */
    static CheckedFile check(MultipartFile file, boolean inline) {
        String name = cleanName(file.getOriginalFilename());

        byte[] content = read(file);

        if (content.length == 0) {
            throw refused("%s is empty.".formatted(name));
        }

        if (content.length > MAX_BYTES) {
            throw refused("%s is larger than 10 MB.".formatted(name));
        }

        String contentType = normalise(file.getContentType());

        if (inline && !PICTURE_TYPES.contains(contentType)) {
            throw refused("Only PNG, JPG, GIF or WebP images can be placed in the text.");
        }

        FileKind expected = ALLOWED.get(contentType);

        if (expected == null) {
            throw refused("%s: this type of file cannot be attached.".formatted(name));
        }

        if (FileSniffer.detect(content) != expected) {
            throw refused("The content of %s does not match its type.".formatted(name));
        }

        return new CheckedFile(name, contentType, content);
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new UnknownTechnicalException("The uploaded file could not be read.", failure);
        }
    }

    /** The type without parameters such as a charset, in lower case; empty when the browser sent none. */
    private static String normalise(String contentType) {
        if (contentType == null) {
            return "";
        }

        int parameters = contentType.indexOf(';');
        String type = parameters < 0
                ? contentType
                : contentType.substring(0, parameters);

        return type.strip().toLowerCase(Locale.ROOT);
    }

    /** The name without a path or control characters, cut to the length the column allows. */
    private static String cleanName(String original) {
        String name = original == null
                ? ""
                : original;

        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.codePoints()
                .filter(codePoint -> !Character.isISOControl(codePoint))
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString()
                .strip();

        if (name.isEmpty()) {
            throw refused("The file needs a name.");
        }

        return name.codePointCount(0, name.length()) <= MAX_NAME_LENGTH
                ? name
                : name.substring(0, name.offsetByCodePoints(0, MAX_NAME_LENGTH));
    }

    private static InvalidInputException refused(String message) {
        return new InvalidInputException(message, FIELD);
    }
}
