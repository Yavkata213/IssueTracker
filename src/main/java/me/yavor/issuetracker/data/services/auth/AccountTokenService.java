package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.account.AccountToken;
import me.yavor.issuetracker.data.enums.TokenPurpose;
import me.yavor.issuetracker.data.repositories.account.AccountTokenRepository;
import me.yavor.issuetracker.data.services.security.SecureTokens;
import me.yavor.issuetracker.data.services.security.properties.AccountProperties;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** The single-use links that are sent by email. */
@Service
@RequiredArgsConstructor
public class AccountTokenService {
    /** The answer for a link that cannot be used, whatever the reason. */
    static final String BAD_LINK = "This link has expired or was already used.";

    private final AccountTokenRepository accountTokenRepository;
    private final AccountProperties accountProperties;

    /** Creates a new link token and withdraws older open ones of the same kind. Returns the raw token. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String issue(UUID userId, TokenPurpose purpose) {
        accountTokenRepository.withdrawOpen(userId, purpose, DateUtils.now());

        String raw = SecureTokens.random();

        AccountToken token = new AccountToken();
        token.setUserId(userId);
        token.setPurpose(purpose);
        token.setTokenHash(SecureTokens.hash(raw));
        token.setExpiresAt(DateUtils.now().plus(lifetimeOf(purpose)));

        accountTokenRepository.save(token);

        return raw;
    }

    /** The token behind a link, only while it is unused and not expired. */
    @Transactional(readOnly = true)
    public Optional<AccountToken> findUsable(String raw, TokenPurpose purpose) {
        return accountTokenRepository.findByTokenHashAndPurpose(SecureTokens.hash(raw), purpose)
                .filter(token -> token.getUsedAt() == null && token.getExpiresAt().isAfter(DateUtils.now()));
    }

    /** Uses the token up. False when someone else did so first. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean consume(AccountToken token) {
        return accountTokenRepository.consume(token.getId(), DateUtils.now()) == 1;
    }

    private Duration lifetimeOf(TokenPurpose purpose) {
        return switch (purpose) {
            case VERIFY_EMAIL -> accountProperties.verificationLinkLifetime();
            case RESET_PASSWORD -> accountProperties.resetLinkLifetime();
        };
    }
}
