package me.yavor.issuetracker.data.services.attachment;

/** An uploaded file that passed the checks: a clean name, the type its bytes really have, and the bytes. */
record CheckedFile(String fileName, String contentType, byte[] content) {
}
