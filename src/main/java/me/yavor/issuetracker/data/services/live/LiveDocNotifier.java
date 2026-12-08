package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

/** Tells everyone who has the live text of an issue open that it was replaced and has to be opened again. */
@Component
@RequiredArgsConstructor
public class LiveDocNotifier {
    private final LiveRegistry liveRegistry;
    private final JsonMapper jsonMapper;

    /** The text was replaced (a version was restored). Call it under the lock of the issue. */
    public void reset(UUID issueId) {
        String text = jsonMapper.writeValueAsString(LiveDocMessage.reset(issueId));

        liveRegistry.membersOfDoc(issueId).forEach(member -> member.send(text));
    }
}
