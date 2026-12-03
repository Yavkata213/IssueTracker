package me.yavor.issuetracker.utils.accounts;

import java.util.UUID;

/** A confirmed account made for a test, with the access token of its sign-in. */
public record TestPerson(UUID id, String accessToken) {
    /** The value of the Authorization header. */
    public String bearer() {
        return "Bearer " + accessToken;
    }

    /** Never prints the token. */
    @Override
    public String toString() {
        return "TestPerson[" + id + "]";
    }
}
