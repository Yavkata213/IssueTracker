package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.enums.LiveTopicType;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Tells everyone following an issue who has it open (one entry per person, however many tabs). */
@Component
@RequiredArgsConstructor
class LivePresence {
    private final LiveRegistry liveRegistry;
    private final UserRepository userRepository;
    private final JsonMapper jsonMapper;

    void publish(UUID issueId) {
        LiveTopic topic = new LiveTopic(LiveTopicType.ISSUE, issueId);

        List<LiveConnection> watchers = liveRegistry.followersOf(topic);

        if (watchers.isEmpty()) {
            return;
        }

        Set<UUID> userIds = watchers.stream()
                .map(LiveConnection::userId)
                .collect(Collectors.toSet());

        List<LiveViewer> viewers = userRepository.findAllById(userIds).stream()
                .map(LivePresence::toViewer)
                .sorted(Comparator.comparing(LiveViewer::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        String text = jsonMapper.writeValueAsString(LiveViewersMessage.of(issueId, viewers));

        watchers.forEach(watcher -> watcher.send(text));
    }

    private static LiveViewer toViewer(User user) {
        return new LiveViewer(user.getId(), user.getDisplayName());
    }
}
