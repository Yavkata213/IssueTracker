package me.yavor.issuetracker.data.services.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.EmailRequest;
import me.yavor.issuetracker.data.dtos.account.LinkStatusResponse;
import me.yavor.issuetracker.data.dtos.account.NewPasswordRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Forgot and reset password. */
@RestController
@RequestMapping("/api/auth/password-reset")
@RequiredArgsConstructor
public class PasswordResetController {
    private final PasswordResetService passwordResetService;

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void request(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        passwordResetService.request(body.email(), request.getRemoteAddr());
    }

    @GetMapping("/{token}")
    public LinkStatusResponse check(@PathVariable String token) {
        return new LinkStatusResponse(passwordResetService.isLinkUsable(token));
    }

    @PostMapping("/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable String token, @Valid @RequestBody NewPasswordRequest body) {
        passwordResetService.reset(token, body.password());
    }
}
