package me.yavor.issuetracker.data.services.live;

import me.yavor.issuetracker.data.enums.LiveTopicType;

import java.util.UUID;

/** What a connection follows: a section (its changes) or an issue (its viewers). The id is the section or issue id. */
public record LiveTopic(LiveTopicType type, UUID id) {
}
