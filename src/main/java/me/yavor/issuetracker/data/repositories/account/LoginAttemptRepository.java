package me.yavor.issuetracker.data.repositories.account;

import me.yavor.issuetracker.data.entities.account.LoginAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, String> {
    /**
     * Counts a sign-in attempt before the password is checked, in one statement, so parallel
     * guesses cannot slip past the limit. Returns the time the email is locked until, or null
     * when the attempt may go ahead. A successful sign-in removes the row again.
     */
    @Query(nativeQuery = true, value = """
            INSERT INTO login_attempts (email, failed_count, locked_until, updated_at)
            VALUES (:email, 1, NULL, :now)
            ON CONFLICT (email) DO UPDATE SET
                failed_count = CASE
                    WHEN login_attempts.locked_until > :now THEN login_attempts.failed_count
                    WHEN login_attempts.locked_until IS NOT NULL THEN 1
                    ELSE login_attempts.failed_count + 1 END,
                locked_until = CASE
                    WHEN login_attempts.locked_until > :now THEN login_attempts.locked_until
                    WHEN login_attempts.locked_until IS NULL AND login_attempts.failed_count + 1 > :maxAttempts
                        THEN CAST(:lockUntil AS timestamp)
                    ELSE NULL END,
                updated_at = :now
            RETURNING locked_until
            """)
    LocalDateTime register(@Param("email") String email,
                           @Param("now") LocalDateTime now,
                           @Param("maxAttempts") int maxAttempts,
                           @Param("lockUntil") LocalDateTime lockUntil);

    @Modifying(flushAutomatically = true)
    @Query("delete from LoginAttempt a where a.email = :email")
    void clear(@Param("email") String email);
}
