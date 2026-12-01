package me.yavor.issuetracker.data.services.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.ConfirmEmailRequest;
import me.yavor.issuetracker.data.dtos.account.EmailRequest;
import me.yavor.issuetracker.data.dtos.account.LinkStatusResponse;
import me.yavor.issuetracker.data.dtos.account.SignUpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sign-up and email confirmation. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class RegistrationController {
    private final RegistrationService registrationService;

    @PostMapping("/sign-up")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void signUp(@Valid @RequestBody SignUpRequest body, HttpServletRequest request) {
        registrationService.signUp(body.displayName(), body.email(), body.password(), request.getRemoteAddr());
    }

    /** Only looks: opening the link must not use it up, because mail scanners open links. */
    @GetMapping("/verify-email/{token}")
    public LinkStatusResponse check(@PathVariable String token) {
        return new LinkStatusResponse(registrationService.isLinkUsable(token));
    }

    @PostMapping("/verify-email/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@PathVariable String token, @Valid @RequestBody ConfirmEmailRequest body,
                       HttpServletRequest request) {
        registrationService.verifyEmail(token, body.password(), request.getRemoteAddr());
    }

    @PostMapping("/verify-email/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resend(@Valid @RequestBody EmailRequest body, HttpServletRequest request) {
        registrationService.resendVerification(body.email(), request.getRemoteAddr());
    }
}
