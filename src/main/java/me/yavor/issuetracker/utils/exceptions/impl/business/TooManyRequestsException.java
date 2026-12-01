package me.yavor.issuetracker.utils.exceptions.impl.business;

/** A rate limit or lock-out was hit (HTTP 429). */
public class TooManyRequestsException extends BusinessException {
    public TooManyRequestsException(String message) {
        super(message);
    }
}
