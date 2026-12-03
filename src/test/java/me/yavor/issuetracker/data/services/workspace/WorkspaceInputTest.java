package me.yavor.issuetracker.data.services.workspace;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkspaceInputTest {
    @Test
    void aNameIsTrimmedAndLimited() {
        assertEquals("Acme Studio", WorkspaceInput.requireName("  Acme Studio \n"));
        assertEquals(60, WorkspaceInput.requireName("x".repeat(60)).length());

        assertEquals("name", assertThrows(InvalidInputException.class, () -> WorkspaceInput.requireName("   ")).field());
        assertEquals("name",
                assertThrows(InvalidInputException.class, () -> WorkspaceInput.requireName("x".repeat(61))).field());
    }

    @Test
    void aSlugHasLowerCaseLettersDigitsAndSingleHyphens() {
        assertEquals("acme-2", WorkspaceInput.requireSlug(" acme-2 "));
        assertEquals("abc", WorkspaceInput.requireSlug("abc"));
        assertEquals(40, WorkspaceInput.requireSlug("a".repeat(40)).length());

        for (String bad : List.of("ab", "Acme", "acme_studio", "-acme", "acme-", "ac--me", "acme studio",
                "a".repeat(41), "ümlaut", "")) {
            assertEquals("slug", assertThrows(InvalidInputException.class, () -> WorkspaceInput.requireSlug(bad)).field(),
                    bad);
        }
    }

    @Test
    void reservedAddressesAreRefused() {
        for (String reserved : List.of("www", "api", "admin")) {
            InvalidInputException refused =
                    assertThrows(InvalidInputException.class, () -> WorkspaceInput.requireSlug(reserved));

            assertEquals("slug", refused.field());
            assertEquals("This URL is reserved. Please choose another one.", refused.getMessage());
        }
    }
}
