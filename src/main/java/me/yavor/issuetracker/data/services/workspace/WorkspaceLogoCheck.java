package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.data.enums.FileKind;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.technical.UnknownTechnicalException;
import me.yavor.issuetracker.utils.general.FileSniffer;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Decides whether an upload may be the logo of a workspace: a PNG or JPG (decided by the bytes, not by the reported
 * type), at most 2 MB, square, 128 to 4096 px. Only the header of the picture is read, never its pixels. Mirrors
 * {@code LIMITS} and {@code checkLogoFile} in the frontend (src/utils/limits.ts, GeneralTab.tsx).
 */
final class WorkspaceLogoCheck {
    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int MIN_PIXELS = 128;
    static final int MAX_PIXELS = 4096;
    private static final String FIELD = "logo";

    private WorkspaceLogoCheck() {
    }

    /** @throws InvalidInputException (field "logo") when the upload is refused */
    static CheckedLogo check(MultipartFile file) {
        byte[] content = read(file);

        if (content.length > MAX_BYTES) {
            throw refused("The logo must be at most 2 MB.");
        }

        FileKind kind = FileSniffer.detect(content);

        if (kind != FileKind.PNG && kind != FileKind.JPEG) {
            throw refused("The logo must be a PNG or JPG image.");
        }

        int[] size = sizeOf(content);

        if (size[0] != size[1]) {
            throw refused("The logo must be square.");
        }

        if (size[0] < MIN_PIXELS) {
            throw refused("The logo must be at least %d × %d px.".formatted(MIN_PIXELS, MIN_PIXELS));
        }

        if (size[0] > MAX_PIXELS) {
            throw refused("The logo must be at most %d × %d px.".formatted(MAX_PIXELS, MAX_PIXELS));
        }

        String contentType = kind == FileKind.PNG
                ? "image/png"
                : "image/jpeg";

        return new CheckedLogo(contentType, content);
    }

    /** Width and height from the header of the picture. */
    private static int[] sizeOf(byte[] content) {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);

            if (!readers.hasNext()) {
                throw refused("The logo is not a valid image.");
            }

            ImageReader reader = readers.next();

            try {
                reader.setInput(stream);

                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (IOException failure) {
            throw refused("The logo is not a valid image.");
        }
    }

    private static byte[] read(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new UnknownTechnicalException("The uploaded logo could not be read.", failure);
        }
    }

    private static InvalidInputException refused(String message) {
        return new InvalidInputException(message, FIELD);
    }
}
