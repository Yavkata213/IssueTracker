package me.yavor.issuetracker.data.services.auth;

import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** The rules for what a person types into the account forms. They match the frontend's limits. */
public final class AccountInput {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final int MAX_EMAIL = 254;
    private static final int MAX_NAME = 80;
    private static final int MIN_PASSWORD = 10;
    /** bcrypt looks at the first 72 bytes only, so longer passwords are refused. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private AccountInput() {
    }

    /** Emails are stored and compared trimmed and in lower case. */
    public static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String normalized) {
        return normalized.length() <= MAX_EMAIL && EMAIL.matcher(normalized).matches();
    }

    public static String requireEmail(String email) {
        String normalized = normalizeEmail(email);

        if (!isValidEmail(normalized)) {
            throw new InvalidInputException("Enter a valid email address.", "email");
        }

        return normalized;
    }

    public static String requireName(String name) {
        String trimmed = name.strip();

        if (trimmed.isEmpty()) {
            throw new InvalidInputException("Name is required.", "displayName");
        }

        if (trimmed.length() > MAX_NAME) {
            throw new InvalidInputException("Name must be at most %d characters.".formatted(MAX_NAME), "displayName");
        }

        return trimmed;
    }

    /** Whether bcrypt can take the whole password. No stored password is longer. */
    static boolean fitsPasswordHash(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
    }

    public static void requireStrongPassword(String password, String email, String name) {
        String lower = password.toLowerCase(Locale.ROOT);
        String lowerName = name.strip().toLowerCase(Locale.ROOT);

        // The first rule that matches names the problem.
        String problem = switch (password) {
            case String p when p.length() < MIN_PASSWORD ->
                    "Use at least %d characters.".formatted(MIN_PASSWORD);
            case String p when !fitsPasswordHash(p) ->
                    "Use at most %d characters (fewer with accents or emoji).".formatted(MAX_PASSWORD_BYTES);
            case String ignored when lower.equals(email) ->
                    "The password must not be your email address.";
            case String ignored when lowerName.length() > 3 && lower.contains(lowerName) ->
                    "The password must not contain your name.";
            case String p when p.chars().distinct().count() == 1 ->
                    "Choose a password that is harder to guess.";
            case String p when p.codePoints().noneMatch(Character::isUpperCase) ->
                    "Add at least one uppercase letter.";
            case String p when p.codePoints().noneMatch(Character::isLowerCase) ->
                    "Add at least one lowercase letter.";
            case String p when p.codePoints().noneMatch(Character::isDigit) ->
                    "Add at least one digit.";
            case String p when p.codePoints().allMatch(Character::isLetterOrDigit) ->
                    "Add at least one special symbol, such as ! or -.";
            default -> null;
        };

        if (problem != null) {
            throw new InvalidInputException(problem, "password");
        }
    }
}
