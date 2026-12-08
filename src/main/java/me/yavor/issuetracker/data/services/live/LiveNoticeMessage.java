package me.yavor.issuetracker.data.services.live;

import java.util.UUID;

/**
 * A message to the browser about the connection itself: {@code ready} (signed in), {@code error} (a message was
 * refused; the ids say which subscription) or {@code revoked} (a subscription ended because access ended).
 */
public record LiveNoticeMessage(String type, String message, UUID sectionId, UUID issueId) {
    static LiveNoticeMessage ready() {
        return new LiveNoticeMessage("ready", null, null, null);
    }

    static LiveNoticeMessage error(String message, UUID sectionId, UUID issueId) {
        return new LiveNoticeMessage("error", message, sectionId, issueId);
    }

    static LiveNoticeMessage revoked(UUID sectionId, UUID issueId) {
        return new LiveNoticeMessage("revoked", null, sectionId, issueId);
    }
}
