package me.yavor.issuetracker.data.repositories.account;

import me.yavor.issuetracker.data.entities.account.AccountToken;
import me.yavor.issuetracker.data.enums.TokenPurpose;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public interface AccountTokenRepository extends JpaRepository<AccountToken, UUID> {
    Optional<AccountToken> findByTokenHashAndPurpose(String tokenHash, TokenPurpose purpose);

    /** Uses up a token. Returns 1 only for the first caller while it is still valid. */
    @Modifying(flushAutomatically = true)
    @Query("update AccountToken t set t.usedAt = :now where t.id = :id and t.usedAt is null and t.expiresAt > :now")
    int consume(@Param("id") UUID id, @Param("now") LocalDateTime now);

    /** Withdraws the links of one kind that a user has not used yet. */
    @Modifying(flushAutomatically = true)
    @Query("update AccountToken t set t.usedAt = :now where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    int withdrawOpen(@Param("userId") UUID userId, @Param("purpose") TokenPurpose purpose, @Param("now") LocalDateTime now);
}
