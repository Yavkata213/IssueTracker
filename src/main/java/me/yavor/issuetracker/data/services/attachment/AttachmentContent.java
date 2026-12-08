package me.yavor.issuetracker.data.services.attachment;

/** A file ready to be sent: its name, type and bytes. {@code picture} files are shown in the page, the others downloaded. */
record AttachmentContent(String fileName, String contentType, boolean picture, byte[] bytes) {
}
