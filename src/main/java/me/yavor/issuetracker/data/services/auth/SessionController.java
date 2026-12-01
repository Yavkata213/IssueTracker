package me.yavor.issuetracker.data.services.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.account.SessionResponse;
import me.yavor.issuetracker.data.dtos.account.SignInRequest;
import me.yavor.issuetracker.data.services.security.RefreshCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Sign-in, refresh and sign-out. */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class SessionController {
    private final SignInService signInService;
    private final SessionService sessionService;
    private final RefreshCookie refreshCookie;

    @PostMapping("/sign-in")
    public ResponseEntity<SessionResponse> signIn(@Valid @RequestBody SignInRequest body, HttpServletRequest request) {
        return withCookie(signInService.signIn(body.email(), body.password(), request.getRemoteAddr()));
    }

    /** A new access token for the session in the cookie; the cookie is replaced as well. */
    @PostMapping("/refresh")
    public ResponseEntity<SessionResponse> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        return withCookie(sessionService.refresh(refreshToken));
    }

    @PostMapping("/sign-out")
    public ResponseEntity<Void> signOut(@CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        sessionService.end(refreshToken);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear().toString()).build();
    }

    private ResponseEntity<SessionResponse> withCookie(IssuedSession session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.create(session.refreshToken()).toString())
                .body(session.response());
    }
}
