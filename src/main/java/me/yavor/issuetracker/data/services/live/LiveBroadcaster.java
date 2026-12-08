package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.enums.LiveTopicType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hands a committed change to everyone following its section. It runs on the thread of the request, after the
 * commit; a connection that cannot be written to is closed, so one slow browser cannot hold the request for long.
 */
@Component
@RequiredArgsConstructor
class LiveBroadcaster {
    private final LiveRegistry liveRegistry;
    private final JsonMapper jsonMapper;

    @TransactionalEventListener
    void onChange(ChangeEvent event) {
        String text = jsonMapper.writeValueAsString(LiveChangeMessage.of(event));

        liveRegistry.followersOf(new LiveTopic(LiveTopicType.SECTION, event.sectionId()))
                .forEach(connection -> connection.send(text));
    }
}
