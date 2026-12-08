package me.yavor.issuetracker.data.services.live;

import java.util.List;

/**
 * What a client needs to open the live text of an issue.
 *
 * @param updates the stored updates, oldest first
 * @param seq     the number of the newest one (0 when none): everything after it is relayed to the client
 * @param canEdit whether the user may change the text
 * @param description the stored JSON text, only when there are no updates (the browser starts the shared text from it); else null
 */
record LiveDocState(List<byte[]> updates, long seq, boolean canEdit, String description) {
}
