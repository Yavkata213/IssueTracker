package me.yavor.issuetracker.data.services.auth;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.repositories.account.LoginAttemptRepository;
import me.yavor.issuetracker.data.services.security.properties.AccountProperties;
import me.yavor.issuetracker.utils.exceptions.impl.business.TooManyRequestsException;
import me.yavor.issuetracker.utils.general.DateUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/** Too many wrong passwords lock an email for a while, whether or not it has an account. */
@Service
@RequiredArgsConstructor
public class LoginAttemptService {
    private final LoginAttemptRepository loginAttemptRepository;
    private final AccountProperties accountProperties;

    /**
     * Counts an attempt before the password is checked and refuses it while the email is locked.
     * Its own transaction, so the count stays when the sign-in fails afterwards.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = TooManyRequestsException.class)
    public void register(String email) {
        LocalDateTime now = DateUtils.now();

        LocalDateTime lockedUntil = loginAttemptRepository.register(email, now, accountProperties.maxFailedSignIns(),
                now.plus(accountProperties.lockDuration()));

        if (lockedUntil != null && lockedUntil.isAfter(now)) {
            long minutes = Math.max(1, (Duration.between(now, lockedUntil).toSeconds() + 59) / 60);

            throw new TooManyRequestsException("Too many attempts. Try again in %d minutes.".formatted(minutes));
        }
    }

    /** After a successful sign-in or a password reset. */
    @Transactional
    public void clear(String email) {
        loginAttemptRepository.clear(email);
    }
}
