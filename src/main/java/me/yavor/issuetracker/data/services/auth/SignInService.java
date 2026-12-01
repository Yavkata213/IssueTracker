package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.general.DateUtils;
import me.yavor.issuetracker.utils.threading.LockManager;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Checks an email and password and starts a session. */
@Service
@RequiredArgsConstructor
public class SignInService {
    private static final String WRONG_CREDENTIALS = "Email or password is wrong.";

    private final UserRepository userRepository;
    private final PasswordCheck passwordCheck;
    private final LoginAttemptService loginAttemptService;
    private final SessionService sessionService;
    private final LockManager lockManager;

    /** Not one transaction on purpose: the attempt counter must be kept when the sign-in fails. */
    public IssuedSession signIn(String email, String password, String clientIp) {
        passwordCheck.limitClient(clientIp);

        String normalized = AccountInput.normalizeEmail(email);
        if (!AccountInput.isValidEmail(normalized) || password.isEmpty()) {
            throw new InvalidInputException(WRONG_CREDENTIALS);
        }
        loginAttemptService.register(normalized);

        UUID userId = userRepository.findByEmail(normalized).map(User::getId).orElse(null);
        // Unknown emails are locked too: requests sent at once then queue up for them just as they
        // do for accounts, so their timing does not show which emails are registered.
        Object lockKey = userId == null ? normalized : userId;

        lockManager.lock(User.class, lockKey);
        try {
            if (userId == null) {
                passwordCheck.imitate(password);
                throw new InvalidInputException(WRONG_CREDENTIALS);
            }
            return signInLocked(userId, password);
        } finally {
            lockManager.markAsCompleted(User.class, lockKey);
        }
    }

    private IssuedSession signInLocked(UUID userId, String password) {
        // Read under the lock: a password reset may have finished while this request waited.
        User user = userRepository.findById(userId)
                .filter(found -> passwordCheck.matches(password, found.getPasswordHash()))
                .filter(User::isActive)
                .orElseThrow(() -> new InvalidInputException(WRONG_CREDENTIALS));
        loginAttemptService.clear(user.getEmail());

        // Only someone who knows the password learns that the address is not confirmed yet.
        if (!user.isEmailVerified()) {
            throw new InvalidInputException(
                    "Confirm your email address first. The link is in the message we sent you.", "emailNotVerified");
        }
        user.setLastLoginAt(DateUtils.now());
        return sessionService.start(userRepository.save(user));
    }
}
