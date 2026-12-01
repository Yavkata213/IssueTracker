package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.account.AccountToken;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.enums.TokenPurpose;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.services.mail.AccountMails;
import me.yavor.issuetracker.data.services.security.RateLimiter;
import me.yavor.issuetracker.data.services.security.properties.RateLimitProperties;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/** "Forgot password": a link by email, then a new password. */
@Service
@RequiredArgsConstructor
public class PasswordResetService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccountTokenService accountTokenService;
    private final SessionService sessionService;
    private final LoginAttemptService loginAttemptService;
    private final AccountMails accountMails;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimitProperties;
    private final TransactionTemplate transactionTemplate;
    private final LockManager lockManager;

    /** The same answer for every address. Only an existing account gets an email. */
    @Transactional
    public void request(String email, String clientIp) {
        rateLimiter.check("account:ip:" + clientIp, rateLimitProperties.accountPerIp(), RateLimitProperties.HOURLY);

        String address = AccountInput.requireEmail(email);

        rateLimiter.check("mail:reset:" + address, rateLimitProperties.mailPerEmail(), RateLimitProperties.HOURLY);

        userRepository.findByEmail(address)
                .filter(User::isActive)
                .ifPresent(user -> accountMails.sendPasswordReset(
                        address, accountTokenService.issue(user.getId(), TokenPurpose.RESET_PASSWORD)));
    }

    @Transactional(readOnly = true)
    public boolean isLinkUsable(String token) {
        return accountTokenService.findUsable(token, TokenPurpose.RESET_PASSWORD).isPresent();
    }

    /** Sets the password, signs out every session and lifts a lock. The link works once. */
    public void reset(String rawToken, String password) {
        UUID userId = usableLink(rawToken).getUserId();

        lockManager.lock(User.class, userId);
        try {
            transactionTemplate.executeWithoutResult(status -> resetLocked(rawToken, password));
        } finally {
            lockManager.markAsCompleted(User.class, userId);
        }
    }

    private void resetLocked(String rawToken, String password) {
        AccountToken token = usableLink(rawToken);

        User user = userRepository.findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new ResourceNotFoundException(AccountTokenService.BAD_LINK));

        // Checked before the link is used up, so a refused password can be corrected.
        AccountInput.requireStrongPassword(password, user.getEmail(), user.getDisplayName());

        if (!accountTokenService.consume(token)) {
            throw new ResourceNotFoundException(AccountTokenService.BAD_LINK);
        }

        user.setPasswordHash(passwordEncoder.encode(password));

        // The link arrived in the mailbox, which also proves the address.
        if (!user.isEmailVerified()) {
            user.setEmailVerifiedAt(DateUtils.now());
        }

        userRepository.saveAndFlush(user);

        sessionService.endAll(user.getId());

        loginAttemptService.clear(user.getEmail());
    }

    private AccountToken usableLink(String rawToken) {
        return accountTokenService.findUsable(rawToken, TokenPurpose.RESET_PASSWORD)
                .orElseThrow(() -> new ResourceNotFoundException(AccountTokenService.BAD_LINK));
    }
}
