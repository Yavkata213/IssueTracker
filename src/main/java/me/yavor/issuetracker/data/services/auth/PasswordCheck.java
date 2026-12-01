package me.yavor.issuetracker.data.services.auth;

import me.yavor.issuetracker.data.services.security.RateLimiter;
import me.yavor.issuetracker.data.services.security.properties.RateLimitProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Checking a typed password, as sign-in and email confirmation do. */
@Component
class PasswordCheck {
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimitProperties;
    /** Compared against for unknown emails, so they take as long to refuse as wrong passwords. */
    private final String dummyHash;

    PasswordCheck(PasswordEncoder passwordEncoder, RateLimiter rateLimiter, RateLimitProperties rateLimitProperties) {
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.rateLimitProperties = rateLimitProperties;
        this.dummyHash = passwordEncoder.encode("no account has this password");
    }

    /** One budget per IP address for every place where a password can be guessed. */
    void limitClient(String clientIp) {
        rateLimiter.check("sign-in:ip:" + clientIp, rateLimitProperties.signInPerIp(), rateLimitProperties.signInWindow());
    }

    boolean matches(String password, String hash) {
        return AccountInput.fitsPasswordHash(password) && passwordEncoder.matches(password, hash);
    }

    /** Takes the time of a real check when there is no account to check against. */
    void imitate(String password) {
        matches(password, dummyHash);
    }
}
