package me.yavor.issuetracker.utils.exceptions.impl.business;

/** The user is signed in and a member, but their role does not allow this (HTTP 403). */
public class ForbiddenException extends BusinessException {
    public ForbiddenException(String message) {
        super(message);
    }
}
