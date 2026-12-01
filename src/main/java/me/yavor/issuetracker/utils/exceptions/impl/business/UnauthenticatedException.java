package me.yavor.issuetracker.utils.exceptions.impl.business;

/** Nobody is signed in, or the session is no longer valid (HTTP 401). */
public class UnauthenticatedException extends BusinessException {
    public UnauthenticatedException(String message) {
        super(message);
    }
}
