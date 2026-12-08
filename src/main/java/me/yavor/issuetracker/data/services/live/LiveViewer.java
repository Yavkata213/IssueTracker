package me.yavor.issuetracker.data.services.live;

import java.util.UUID;

/** A person who has an issue open; the name is the one every member sees in the app. */
public record LiveViewer(UUID userId, String displayName) {
}
