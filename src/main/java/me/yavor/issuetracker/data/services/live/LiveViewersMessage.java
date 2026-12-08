package me.yavor.issuetracker.data.services.live;

import java.util.List;
import java.util.UUID;

/** Who has the issue open right now. Sent to everyone following the issue whenever that changes. */
public record LiveViewersMessage(String type, UUID issueId, List<LiveViewer> viewers) {
    static LiveViewersMessage of(UUID issueId, List<LiveViewer> viewers) {
        return new LiveViewersMessage("viewers", issueId, viewers);
    }
}
