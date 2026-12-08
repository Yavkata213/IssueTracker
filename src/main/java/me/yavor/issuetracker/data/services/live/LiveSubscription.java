package me.yavor.issuetracker.data.services.live;

import java.util.UUID;

/** A followed topic with the workspace and section it was checked against, so the check can be repeated. */
public record LiveSubscription(LiveTopic topic, UUID workspaceId, UUID sectionId) {
}
