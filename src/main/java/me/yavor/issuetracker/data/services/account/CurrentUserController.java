package me.yavor.issuetracker.data.services.account;

import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.UserResponse;
import me.yavor.issuetracker.data.services.security.AuthenticatedUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in user. The id always comes from the verified token, never from the request. */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class CurrentUserController {
    private final AccountService accountService;

    @GetMapping
    public UserResponse currentUser(@AuthenticationPrincipal Jwt token) {
        return accountService.currentUser(AuthenticatedUser.idOf(token));
    }
}
