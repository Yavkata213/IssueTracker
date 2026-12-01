package me.yavor.issuetracker.data.services.auth;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccountInputTest {
    private static final String EMAIL = "nora@example.com";
    private static final String NAME = "Nora Test";

    @Test
    void acceptsAStrongPassword() {
        assertDoesNotThrow(() -> AccountInput.requireStrongPassword("Correct-Horse-2026", EMAIL, NAME));
    }

    @Test
    void refusesAShortPassword() {
        assertProblem("Use at least 10 characters.", "Short-1", EMAIL, NAME);
    }

    @Test
    void refusesWhatTheHashCannotTakeWhole() {
        // 37 characters, but 74 bytes.
        assertProblem("Use at most 72 characters (fewer with accents or emoji).", "é".repeat(37), EMAIL, NAME);
    }

    @Test
    void refusesTheEmailAddress() {
        assertProblem("The password must not be your email address.", "Nora@Example.com", EMAIL, NAME);
    }

    @Test
    void refusesTheName() {
        assertProblem("The password must not contain your name.", "my-nora test-2026", EMAIL, " Nora Test ");
    }

    @Test
    void allowsAShortNameInside() {
        assertDoesNotThrow(() -> AccountInput.requireStrongPassword("Bob-likes-2026", EMAIL, "Bob"));
    }

    @Test
    void refusesOneRepeatedCharacter() {
        assertProblem("Choose a password that is harder to guess.", "aaaaaaaaaaaa", EMAIL, NAME);
    }

    private static void assertProblem(String expected, String password, String email, String name) {
        InvalidInputException refusal = assertThrows(InvalidInputException.class,
                () -> AccountInput.requireStrongPassword(password, email, name));

        assertEquals(expected, refusal.getMessage());
        assertEquals("password", refusal.field());
    }
}
