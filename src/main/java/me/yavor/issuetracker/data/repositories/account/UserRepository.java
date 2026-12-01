package me.yavor.issuetracker.data.repositories.account;

import me.yavor.issuetracker.data.entities.account.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    /** The email must already be normalised (trimmed, lower case). */
    Optional<User> findByEmail(String email);
}
