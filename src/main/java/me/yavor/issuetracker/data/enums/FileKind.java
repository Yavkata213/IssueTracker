package me.yavor.issuetracker.data.enums;

/** What the bytes of a file really are, found by reading them (see FileSniffer), not by trusting the reported type. */
public enum FileKind {
    PNG,
    JPEG,
    GIF,
    WEBP,
    PDF,
    /** A ZIP archive; also what Word, Excel and PowerPoint documents of the current formats are. */
    ZIP,
    /** The old Word, Excel and PowerPoint formats. */
    OLE,
    /** Plain text: no signature of another kind and no binary control characters. */
    TEXT,
    /** Anything else. */
    UNKNOWN
}
