package me.yavor.issuetracker.data.dtos.audit;

import java.util.List;

/** A page of entries, newest first. {@code nextBefore} is passed as {@code before} to get the next (older) page; null on the last. */
public record AuditLogPage(List<AuditEntryResponse> entries, Long nextBefore) {
}
