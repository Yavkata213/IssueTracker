package me.yavor.issuetracker.data.services.live;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is connected and what they follow. In memory, so right for one running instance only (several would need a
 * shared broker); everything is forgotten on restart and the browsers reconnect.
 */
@Component
class LiveRegistry {
    private final Map<String, LiveConnection> connections = new ConcurrentHashMap<>();
    private final Map<LiveTopic, Set<LiveConnection>> followers = new ConcurrentHashMap<>();
    private final Map<UUID, Set<LiveConnection>> docMembers = new ConcurrentHashMap<>();

    void add(LiveConnection connection) {
        connections.put(connection.id(), connection);
    }

    LiveConnection find(String sessionId) {
        return connections.get(sessionId);
    }

    Collection<LiveConnection> all() {
        return List.copyOf(connections.values());
    }

    long countOfUser(UUID userId) {
        return connections.values().stream()
                .filter(connection -> userId.equals(connection.userId()))
                .count();
    }

    void follow(LiveConnection connection, LiveTopic topic) {
        followers.computeIfAbsent(topic, ignored -> ConcurrentHashMap.newKeySet()).add(connection);
    }

    void unfollow(LiveConnection connection, LiveTopic topic) {
        // Returning null removes the entry once nobody follows the topic.
        followers.computeIfPresent(topic, (ignored, set) -> {
            set.remove(connection);

            return set.isEmpty()
                    ? null
                    : set;
        });
    }

    List<LiveConnection> followersOf(LiveTopic topic) {
        Set<LiveConnection> set = followers.get(topic);

        return set == null
                ? List.of()
                : new ArrayList<>(set);
    }

    void enterDoc(LiveConnection connection, UUID issueId) {
        docMembers.computeIfAbsent(issueId, ignored -> ConcurrentHashMap.newKeySet()).add(connection);
    }

    void leaveDoc(LiveConnection connection, UUID issueId) {
        docMembers.computeIfPresent(issueId, (ignored, set) -> {
            set.remove(connection);

            return set.isEmpty()
                    ? null
                    : set;
        });
    }

    /** The connections that have the text of the issue open. */
    List<LiveConnection> membersOfDoc(UUID issueId) {
        Set<LiveConnection> set = docMembers.get(issueId);

        return set == null
                ? List.of()
                : new ArrayList<>(set);
    }

    /** Forgets the connection and returns the topics it followed. */
    Set<LiveSubscription> remove(LiveConnection connection) {
        connections.remove(connection.id());

        Set<LiveSubscription> followed = connection.subscriptions();

        followed.forEach(subscription -> unfollow(connection, subscription.topic()));

        return followed;
    }
}
