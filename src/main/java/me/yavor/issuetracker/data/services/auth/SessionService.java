package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.SessionResponse;
import me.yavor.issuetracker.data.dtos.account.UserResponse;
import me.yavor.issuetracker.data.entities.account.RefreshToken;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.repositories.account.RefreshTokenRepository;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.services.security.SecureTokens;
import me.yavor.issuetracker.data.services.security.properties.SecurityProperties;
import me.yavor.issuetracker.utils.exceptions.impl.business.UnauthenticatedException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;

/**
 * Sessions: a refresh token is exchanged for a new access token and a new refresh token. Each one
 * works once.
 */
@Service
@RequiredArgsConstructor
public class SessionService {
    private static final Logger logger = LogManager.getLogger(SessionService.class);
    private static final String ENDED = "Your session has ended. Please sign in again.";

    private final RefreshTokenRepository refreshTokenRepository;
    private final UserRepository userRepository;
    private final AccessTokenService accessTokenService;
    private final SecurityProperties securityProperties;
    private final TransactionTemplate transactionTemplate;
    private final LockManager lockManager;

    @Transactional
    public IssuedSession start(User user) {
        return issue(user, UUID.randomUUID());
    }

    /** Exchanges a refresh token for a new session response and the next token. */
    public IssuedSession refresh(String rawToken) {
        UUID userId = find(rawToken).map(RefreshToken::getUserId).orElseThrow(SessionService::ended);

        lockManager.lock(User.class, userId);
        try {
            // A refusal is an empty result and is thrown after the commit, so revocations are kept.
            return transactionTemplate.execute(status -> rotate(rawToken)).orElseThrow(SessionService::ended);
        } finally {
            lockManager.markAsCompleted(User.class, userId);
        }
    }

    /** Signing out. An unknown or missing token is fine: there is nothing left to end. */
    public void end(String rawToken) {
        find(rawToken).ifPresent(token -> {
            lockManager.lock(User.class, token.getUserId());
            try {
                transactionTemplate.executeWithoutResult(
                        status -> refreshTokenRepository.revokeSession(token.getSessionId(), DateUtils.now()));
            } finally {
                lockManager.markAsCompleted(User.class, token.getUserId());
            }
        });
    }

    /** Signs the user out on every device. */
    @Transactional
    public void endAll(UUID userId) {
        refreshTokenRepository.revokeAllOfUser(userId, DateUtils.now());
    }

    private Optional<RefreshToken> find(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }

        return refreshTokenRepository.findByTokenHash(SecureTokens.hash(rawToken));
    }

    /** Runs under the user's lock and reads the token again. Empty when the session is over. */
    private Optional<IssuedSession> rotate(String rawToken) {
        RefreshToken token = find(rawToken).orElse(null);

        if (token == null || token.getRevokedAt() != null || !token.getExpiresAt().isAfter(DateUtils.now())) {
            return Optional.empty();
        }

        // A token that was already exchanged is coming back: two parties hold it, so end the session.
        if (token.getUsedAt() != null || refreshTokenRepository.markUsed(token.getId(), DateUtils.now()) != 1) {
            logger.warn("A used refresh token was presented again; session {} is revoked", token.getSessionId());
            refreshTokenRepository.revokeSession(token.getSessionId(), DateUtils.now());
            return Optional.empty();
        }

        User user = userRepository.findById(token.getUserId()).filter(User::isActive).orElse(null);

        if (user == null) {
            refreshTokenRepository.revokeSession(token.getSessionId(), DateUtils.now());
            return Optional.empty();
        }

        return Optional.of(issue(user, token.getSessionId()));
    }

    private static UnauthenticatedException ended() {
        return new UnauthenticatedException(ENDED);
    }

    private IssuedSession issue(User user, UUID sessionId) {
        String raw = SecureTokens.random();

        RefreshToken token = new RefreshToken();
        token.setUserId(user.getId());
        token.setSessionId(sessionId);
        token.setTokenHash(SecureTokens.hash(raw));
        token.setExpiresAt(DateUtils.now().plus(securityProperties.refreshTokenLifetime()));

        refreshTokenRepository.save(token);

        SessionResponse response = new SessionResponse(
                accessTokenService.create(user.getId(), sessionId),
                accessTokenService.lifetimeSeconds(),
                UserResponse.of(user));

        return new IssuedSession(response, raw);
    }
}
