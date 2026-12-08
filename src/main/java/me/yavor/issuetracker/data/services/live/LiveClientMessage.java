package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.enums.LiveTopicType;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

/**
 * What a browser sends. {@code type} is {@code auth} (with {@code token}), {@code subscribe} or {@code unsubscribe}
 * (with {@code topic}, {@code workspaceId}, {@code sectionId} and, for an issue, {@code issueId}) or one of the
 * {@code doc.*} messages of the live text ({@code update} is Base64, {@code json} the text, {@code upTo} the newest
 * update number a compaction covers, {@code clientId} the cursor id of the editor). Overrides
 * {@code toString}: the token must not reach a log.
 */
public record LiveClientMessage(String type, String token, LiveTopicType topic, UUID workspaceId, UUID sectionId,
                                UUID issueId, String update, JsonNode json, Long upTo, Long clientId) {
    @Override
    public String toString() {
        return "LiveClientMessage[type=" + type + "]";
    }
}
