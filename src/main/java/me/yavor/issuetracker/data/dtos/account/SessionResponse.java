package me.yavor.issuetracker.data.dtos.account;

/**
 * Answer of sign-in and refresh. The access token goes into the Authorization header of later
 * requests; the refresh token is not here, it travels in an httpOnly cookie.
 */
public record SessionResponse(String accessToken, long expiresInSeconds, UserResponse user) {
    @Override
    public String toString() {
        return "SessionResponse[hidden]";
    }
}
