package me.yavor.issuetracker.utils.general;

import me.yavor.issuetracker.data.enums.FileKind;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Finds out what a file is from its first bytes. A browser reports the type the file name suggests, which anyone can
 * change, so uploads are decided by this instead.
 */
public final class FileSniffer {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] GIF_87 = "GIF87a".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] GIF_89 = "GIF89a".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] RIFF = "RIFF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] WEBP = "WEBP".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] ZIP = {'P', 'K', 0x03, 0x04};
    private static final byte[] OLE = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1,
            0x1A, (byte) 0xE1};
    private static final int WEBP_FORMAT_AT = 8;

    private FileSniffer() {
    }

    public static FileKind detect(byte[] content) {
        if (startsWith(content, PNG)) {
            return FileKind.PNG;
        }

        if (startsWith(content, JPEG)) {
            return FileKind.JPEG;
        }

        if (isGif(content)) {
            return FileKind.GIF;
        }

        if (isWebp(content)) {
            return FileKind.WEBP;
        }

        if (startsWith(content, PDF)) {
            return FileKind.PDF;
        }

        if (startsWith(content, ZIP)) {
            return FileKind.ZIP;
        }

        if (startsWith(content, OLE)) {
            return FileKind.OLE;
        }

        return isText(content)
                ? FileKind.TEXT
                : FileKind.UNKNOWN;
    }

    private static boolean isGif(byte[] content) {
        return startsWith(content, GIF_87) || startsWith(content, GIF_89);
    }

    /** A WebP file is a RIFF container whose format at byte 8 is "WEBP". */
    private static boolean isWebp(byte[] content) {
        return startsWith(content, RIFF)
                && content.length >= WEBP_FORMAT_AT + WEBP.length
                && Arrays.equals(Arrays.copyOfRange(content, WEBP_FORMAT_AT, WEBP_FORMAT_AT + WEBP.length), WEBP);
    }

    /** Text has no control characters other than tab, line breaks and form feed (so no zero byte). */
    private static boolean isText(byte[] content) {
        for (byte value : content) {
            boolean control = value >= 0 && value < 0x20;
            boolean allowed = value == '\t' || value == '\n' || value == '\r' || value == '\f';

            if (control && !allowed) {
                return false;
            }
        }

        return true;
    }

    private static boolean startsWith(byte[] content, byte[] signature) {
        return content.length >= signature.length
                && Arrays.equals(Arrays.copyOf(content, signature.length), signature);
    }
}
