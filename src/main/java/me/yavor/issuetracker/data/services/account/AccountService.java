package me.yavor.issuetracker.data.services.account;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.UserResponse;
import me.yavor.issuetracker.data.entities.account.User;
import me.yavor.issuetracker.data.repositories.account.UserRepository;
import me.yavor.issuetracker.utils.exceptions.impl.business.UnauthenticatedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountService {
    private final UserRepository userRepository;

    /** A token can outlive its account: a closed account is treated as signed out. */
    @Transactional(readOnly = true)
    public UserResponse currentUser(UUID userId) {
        return userRepository.findById(userId)
                .filter(User::isActive)
                .map(UserResponse::of)
                .orElseThrow(() -> new UnauthenticatedException("Please sign in."));
    }
}
