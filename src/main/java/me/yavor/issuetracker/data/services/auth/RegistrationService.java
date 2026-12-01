package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.account.AccountToken;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.enums.TokenPurpose;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.data.services.mail.AccountMails;
import me.yavor.issuetracker.data.services.security.RateLimiter;
import me.yavor.issuetracker.data.services.security.properties.RateLimitProperties;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Sign-up and confirming the email address. Every answer is the same whether an address is new or
 * already has an account, so nobody can find out who is registered.
 */
@Service
@RequiredArgsConstructor
public class RegistrationService {
    private static final String WRONG_PASSWORD =
            "That password is not right. If you did not choose it, use \"Forgot password\".";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccountTokenService accountTokenService;
    private final AccountMails accountMails;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimitProperties;
    private final TransactionTemplate transactionTemplate;
    private final PasswordCheck passwordCheck;
    private final LoginAttemptService loginAttemptService;
    private final LockManager lockManager;

    public void signUp(String displayName, String email, String password, String clientIp) {
        rateLimiter.check("account:ip:" + clientIp, rateLimitProperties.accountPerIp(), RateLimitProperties.HOURLY);

        String name = AccountInput.requireName(displayName);
        String address = AccountInput.requireEmail(email);

        AccountInput.requireStrongPassword(password, address, name);

        rateLimiter.check("sign-up:email:" + address, rateLimitProperties.signUpPerEmail(), RateLimitProperties.HOURLY);

        // Hashed in every case: it is the slow step, and skipping it would give away existing addresses.
        String hash = passwordEncoder.encode(password);

        lockManager.lock(User.class, address);
        try {
            transactionTemplate.executeWithoutResult(status -> userRepository.findByEmail(address).ifPresentOrElse(
                    this::remind,
                    () -> {
                        User user = new User();
                        user.setEmail(address);
                        user.setDisplayName(name);
                        user.setPasswordHash(hash);
                        User saved = userRepository.saveAndFlush(user);

                        accountMails.sendVerification(
                                address, accountTokenService.issue(saved.getId(), TokenPurpose.VERIFY_EMAIL));
                    }));
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups for one address at the same moment: the other one created the account.
            ExceptionLogger.logException(e);
        } finally {
            lockManager.markAsCompleted(User.class, address);
        }
    }

    /** The address already has an account: tell its owner, and nobody else. */
    private void remind(User existing) {
        if (existing.isEmailVerified()) {
            accountMails.sendAccountExists(existing.getEmail());
        } else {
            accountMails.sendVerification(
                    existing.getEmail(), accountTokenService.issue(existing.getId(), TokenPurpose.VERIFY_EMAIL));
        }
    }

    @Transactional(readOnly = true)
    public boolean isLinkUsable(String token) {
        return accountTokenService.findUsable(token, TokenPurpose.VERIFY_EMAIL).isPresent();
    }

    /**
     * Confirms the address. Needs the link and the account's password: the link proves who owns the
     * mailbox, the password that this person is also the one who chose it. Otherwise someone could
     * sign up with another person's address and wait for the owner to click.
     */
    public void verifyEmail(String rawToken, String password, String clientIp) {
        passwordCheck.limitClient(clientIp);

        UUID userId = usableLink(rawToken).getUserId();

        lockManager.lock(User.class, userId);
        try {
            verifyLocked(userId, rawToken, password);
        } finally {
            lockManager.markAsCompleted(User.class, userId);
        }
    }

    /** Not one transaction on purpose: a wrong password must stay counted. */
    private void verifyLocked(UUID userId, String rawToken, String password) {
        AccountToken link = usableLink(rawToken);

        User account = userRepository.findById(userId).orElseThrow(RegistrationService::badLink);

        if (password.isEmpty()) {
            throw new InvalidInputException("Enter your password.", "password");
        }

        // The same counter and lock as sign-in, so the link gives no extra guesses.
        loginAttemptService.register(account.getEmail());

        if (!passwordCheck.matches(password, account.getPasswordHash())) {
            throw new InvalidInputException(WRONG_PASSWORD, "password");
        }

        transactionTemplate.executeWithoutResult(status -> {
            if (!accountTokenService.consume(link)) {
                throw badLink();
            }

            User user = userRepository.findById(userId).orElseThrow(RegistrationService::badLink);

            if (!user.isEmailVerified()) {
                user.setEmailVerifiedAt(DateUtils.now());
            }

            loginAttemptService.clear(user.getEmail());
        });
    }

    public void resendVerification(String email, String clientIp) {
        rateLimiter.check("account:ip:" + clientIp, rateLimitProperties.accountPerIp(), RateLimitProperties.HOURLY);

        String address = AccountInput.requireEmail(email);

        rateLimiter.check("mail:verify:" + address, rateLimitProperties.mailPerEmail(), RateLimitProperties.HOURLY);

        lockManager.lock(User.class, address);
        try {
            transactionTemplate.executeWithoutResult(status -> userRepository.findByEmail(address)
                    .filter(user -> user.isActive() && !user.isEmailVerified())
                    .ifPresent(user -> accountMails.sendVerification(
                            address, accountTokenService.issue(user.getId(), TokenPurpose.VERIFY_EMAIL))));
        } finally {
            lockManager.markAsCompleted(User.class, address);
        }
    }

    private AccountToken usableLink(String rawToken) {
        return accountTokenService.findUsable(rawToken, TokenPurpose.VERIFY_EMAIL)
                .orElseThrow(RegistrationService::badLink);
    }

    private static ResourceNotFoundException badLink() {
        return new ResourceNotFoundException(AccountTokenService.BAD_LINK);
    }
}
