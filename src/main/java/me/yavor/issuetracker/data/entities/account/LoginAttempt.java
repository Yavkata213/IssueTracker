package me.yavor.issuetracker.data.entities.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** Failed sign-ins of one email address, whether an account exists for it. */
@Entity
@Table(name = "login_attempts")
@Getter
@NoArgsConstructor
public class LoginAttempt {
    @Id
    @Column(columnDefinition = "citext")
    private String email;

    @Column(name = "failed_count", nullable = false)
    private int failedCount;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
