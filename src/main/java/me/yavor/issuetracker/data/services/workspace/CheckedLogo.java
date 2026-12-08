package me.yavor.issuetracker.data.services.workspace;

/** A logo that passed the checks: the type its bytes really have, and the bytes. */
record CheckedLogo(String contentType, byte[] content) {
}
