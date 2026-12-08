package me.yavor.issuetracker.data.services.live;

import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/**
 * A message about the live text of an issue. {@code type} is {@code doc.state} (what a joining browser needs:
 * {@code updates}, {@code seq}, {@code canEdit}), {@code doc.update} (another person's update with its {@code seq}),
 * {@code doc.ack} (your update was stored as {@code seq}), {@code doc.awareness} (cursors of {@code userId}) or
 * {@code doc.gone} (the cursor of {@code clientId} is no longer there) or
 * {@code doc.reset} (the text was replaced by a restored version: open it again). Binary data is Base64.
 */
record LiveDocMessage(String type, UUID issueId, Long seq, String update, List<String> updates, Boolean canEdit,
                      UUID userId, Long clientId, JsonNode description) {
    static LiveDocMessage state(UUID issueId, List<String> updates, long seq, boolean canEdit, JsonNode description) {
        return new LiveDocMessage("doc.state", issueId, seq, null, updates, canEdit, null, null, description);
    }

    static LiveDocMessage update(UUID issueId, String update, long seq) {
        return new LiveDocMessage("doc.update", issueId, seq, update, null, null, null, null, null);
    }

    static LiveDocMessage ack(UUID issueId, long seq) {
        return new LiveDocMessage("doc.ack", issueId, seq, null, null, null, null, null, null);
    }

    static LiveDocMessage awareness(UUID issueId, String data, UUID userId) {
        return new LiveDocMessage("doc.awareness", issueId, null, data, null, null, userId, null, null);
    }

    static LiveDocMessage reset(UUID issueId) {
        return new LiveDocMessage("doc.reset", issueId, null, null, null, null, null, null, null);
    }

    static LiveDocMessage gone(UUID issueId, long clientId) {
        return new LiveDocMessage("doc.gone", issueId, null, null, null, null, null, clientId, null);
    }
}
