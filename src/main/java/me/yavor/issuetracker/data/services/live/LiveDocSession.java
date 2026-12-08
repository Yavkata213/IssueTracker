package me.yavor.issuetracker.data.services.live;

import java.util.UUID;

/**
 * An issue's live text opened by a connection. {@code clientId} is the number the browser's editor uses for its
 * cursor, so the others can remove it when this connection ends.
 */
record LiveDocSession(UUID workspaceId, UUID sectionId, UUID issueId, long clientId) {
}
