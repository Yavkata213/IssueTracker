package me.yavor.issuetracker.data.services.live;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.issue.Issue;
import me.yavor.issuetracker.data.enums.LiveTopicType;
import me.yavor.issuetracker.data.services.issue.IssueVersionScheduler;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.threading.LockedExecutor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * The live text of an issue (the {@code doc.*} messages): joining, relaying updates and cursors to the others who
 * have the same issue open, compacting the stored log and saving the JSON copy. The updates are opaque bytes.
 *
 * <p>Storing an update and handing it on happen together under the lock of the issue, so every browser hears the
 * updates in the order of their numbers, and a browser that joins is registered in the same step that reads the log:
 * it can neither miss an update nor hear one twice. That is what makes the numbers safe to compact by.
 */
@Component
@RequiredArgsConstructor
class LiveDocs {
    private static final String REFUSED = "This is not available.";
    private static final String FAILED = "The text could not be saved.";
    private static final String INVALID = "The message is not valid.";

    private final LiveRegistry liveRegistry;
    private final LiveDocService liveDocService;
    private final LiveAccess liveAccess;
    private final LockedExecutor lockedExecutor;
    private final LiveProperties liveProperties;
    private final IssueVersionScheduler issueVersionScheduler;
    private final JsonMapper jsonMapper;

    /** Handles one {@code doc.*} message of a signed-in connection. A refusal is answered, never thrown. */
    void handle(LiveConnection connection, LiveClientMessage request) {
        UUID issueId = request.issueId();

        try {
            if (issueId == null) {
                throw new InvalidInputException(INVALID, "issueId");
            }

            switch (request.type()) {
                case "doc.join" -> join(connection, request, issueId);
                case "doc.update" -> update(connection, request, issueId);
                case "doc.awareness" -> awareness(connection, request, issueId);
                case "doc.snapshot" -> snapshot(connection, request, issueId);
                case "doc.compact" -> compact(connection, request, issueId);
                case "doc.leave" -> leave(connection, issueId);
                default -> throw new InvalidInputException(INVALID, "type");
            }
        } catch (BusinessException refused) {
            ExceptionLogger.logException(refused);

            UUID sectionId = request.sectionId();
            connection.send(write(LiveNoticeMessage.error(messageOf(refused), sectionId, issueId)));
        } catch (RuntimeException failure) {
            ExceptionLogger.logException(failure);

            connection.send(write(LiveNoticeMessage.error(FAILED, request.sectionId(), issueId)));
        }
    }

    /** The connection ended or the browser left: the others stop showing its cursor. */
    void closeAll(LiveConnection connection) {
        connection.docs().forEach(doc -> leave(connection, doc.issueId()));
    }

    /** After a new token: texts of issues the user can no longer see are closed, and the browser is told. */
    void dropRevoked(LiveConnection connection) {
        for (LiveDocSession doc : connection.docs()) {
            LiveSubscription subscription = new LiveSubscription(
                    new LiveTopic(LiveTopicType.ISSUE, doc.issueId()),
                    doc.workspaceId(), doc.sectionId());

            if (!liveAccess.isAllowed(connection.userId(), subscription)) {
                leave(connection, doc.issueId());

                connection.send(write(LiveNoticeMessage.revoked(doc.sectionId(), doc.issueId())));
            }
        }
    }

    private void join(LiveConnection connection, LiveClientMessage request, UUID issueId) {
        if (request.workspaceId() == null || request.sectionId() == null || request.clientId() == null) {
            throw new InvalidInputException(INVALID, "type");
        }

        if (connection.doc(issueId) == null && connection.docCount() >= liveProperties.maxDocsPerConnection()) {
            throw new InvalidInputException("Too many open texts.", "issueId");
        }

        LiveDocSession doc = new LiveDocSession(request.workspaceId(), request.sectionId(), issueId,
                request.clientId());

        LiveDocState state = lockedExecutor.execute(Issue.class, issueId, () -> {
            LiveDocState loaded = liveDocService.load(connection.userId(), doc.workspaceId(), doc.sectionId(), issueId);

            connection.openDoc(doc);
            liveRegistry.enterDoc(connection, issueId);

            return loaded;
        });

        List<String> updates = state.updates().stream()
                .map(update -> Base64.getEncoder().encodeToString(update))
                .toList();

        JsonNode description = state.description() == null
                ? null
                : jsonMapper.readTree(state.description());

        connection.send(write(LiveDocMessage.state(issueId, updates, state.seq(), state.canEdit(), description)));
    }

    private void update(LiveConnection connection, LiveClientMessage request, UUID issueId) {
        LiveDocSession doc = requireOpen(connection, issueId);
        byte[] update = decode(request.update());

        lockedExecutor.run(Issue.class, issueId, () -> {
            long seq = liveDocService.append(connection.userId(), doc.workspaceId(), doc.sectionId(), issueId, update);

            String encoded = Base64.getEncoder().encodeToString(update);
            String text = write(LiveDocMessage.update(issueId, encoded, seq));

            others(connection, issueId).forEach(member -> member.send(text));

            connection.send(write(LiveDocMessage.ack(issueId, seq)));
        });
    }

    private void awareness(LiveConnection connection, LiveClientMessage request, UUID issueId) {
        requireOpen(connection, issueId);

        if (request.update() == null) {
            throw new InvalidInputException(INVALID, "update");
        }

        String text = write(LiveDocMessage.awareness(issueId, request.update(), connection.userId()));

        others(connection, issueId).forEach(member -> member.send(text));
    }

    private void snapshot(LiveConnection connection, LiveClientMessage request, UUID issueId) {
        LiveDocSession doc = requireOpen(connection, issueId);

        liveDocService.saveSnapshot(connection.userId(), doc.workspaceId(), doc.sectionId(), issueId, request.json());

        issueVersionScheduler.changed(doc.workspaceId(), issueId, connection.userId());
    }

    private void compact(LiveConnection connection, LiveClientMessage request, UUID issueId) {
        LiveDocSession doc = requireOpen(connection, issueId);
        byte[] state = decode(request.update());

        if (request.upTo() == null || request.upTo() < 0) {
            throw new InvalidInputException(INVALID, "upTo");
        }

        long upTo = request.upTo();

        lockedExecutor.run(Issue.class, issueId, () ->
                liveDocService.compact(connection.userId(), doc.workspaceId(), doc.sectionId(), issueId, upTo, state));
    }

    private void leave(LiveConnection connection, UUID issueId) {
        LiveDocSession doc = connection.closeDoc(issueId);

        if (doc == null) {
            return;
        }

        liveRegistry.leaveDoc(connection, issueId);

        String text = write(LiveDocMessage.gone(issueId, doc.clientId()));

        liveRegistry.membersOfDoc(issueId).forEach(member -> member.send(text));

        if (liveRegistry.membersOfDoc(issueId).isEmpty()) {
            saveVersionOfClosedText(issueId);
        }
    }

    /** The last person left: what was typed becomes a version now. A failure is logged, the text itself is safe. */
    private void saveVersionOfClosedText(UUID issueId) {
        try {
            issueVersionScheduler.closed(issueId);
        } catch (RuntimeException failure) {
            ExceptionLogger.logException(failure);
        }
    }

    private List<LiveConnection> others(LiveConnection connection, UUID issueId) {
        return liveRegistry.membersOfDoc(issueId).stream()
                .filter(member -> member != connection)
                .toList();
    }

    private static LiveDocSession requireOpen(LiveConnection connection, UUID issueId) {
        LiveDocSession doc = connection.doc(issueId);

        if (doc == null) {
            throw new InvalidInputException(INVALID, "issueId");
        }

        return doc;
    }

    private static byte[] decode(String base64) {
        if (base64 == null) {
            throw new InvalidInputException(INVALID, "update");
        }

        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException notBase64) {
            throw new InvalidInputException(INVALID, "update");
        }
    }

    /** A refusal about what the user may not see says nothing more than "not available". */
    private static String messageOf(BusinessException refused) {
        return refused instanceof InvalidInputException
                ? refused.getMessage()
                : REFUSED;
    }

    private String write(Object message) {
        return jsonMapper.writeValueAsString(message);
    }
}
