package me.yavor.issuetracker.utils.general;

import me.yavor.issuetracker.data.enums.FileKind;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class FileSnifferTest {
    @Test
    void knownFormatsAreRecognisedByTheirFirstBytes() {
        assertEquals(FileKind.PNG, FileSniffer.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0}));
        assertEquals(FileKind.JPEG, FileSniffer.detect(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}));
        assertEquals(FileKind.GIF, FileSniffer.detect("GIF89a....".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(FileKind.GIF, FileSniffer.detect("GIF87a....".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(FileKind.PDF, FileSniffer.detect("%PDF-1.7".getBytes(StandardCharsets.US_ASCII)));
        assertEquals(FileKind.ZIP, FileSniffer.detect(new byte[]{'P', 'K', 3, 4}));
        assertEquals(FileKind.OLE, FileSniffer.detect(new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1}));
    }

    @Test
    void webpNeedsTheRiffHeaderAndTheWebpFormat() {
        assertEquals(FileKind.WEBP, FileSniffer.detect("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1)));
        // A WAV file is a RIFF container too.
        assertEquals(FileKind.UNKNOWN, FileSniffer.detect("RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals(FileKind.TEXT, FileSniffer.detect("RIFF".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void textHasNoBinaryControlCharacters() {
        assertEquals(FileKind.TEXT, FileSniffer.detect("héllo\tworld\r\nnext\f".getBytes(StandardCharsets.UTF_8)));
        assertEquals(FileKind.TEXT, FileSniffer.detect(new byte[0]));
        assertEquals(FileKind.UNKNOWN, FileSniffer.detect(new byte[]{'a', 0, 'b'}));
        assertEquals(FileKind.UNKNOWN, FileSniffer.detect(new byte[]{'M', 'Z', 1, 2}));
    }

    @Test
    void aShortPrefixIsNotEnough() {
        assertEquals(FileKind.UNKNOWN, FileSniffer.detect(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x01}));
        assertNotEquals(FileKind.JPEG, FileSniffer.detect(new byte[]{(byte) 0xFF, (byte) 0xD8}));
    }
}
