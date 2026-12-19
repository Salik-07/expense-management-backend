package com.salik.expensemanagement.exception;

/*
 * extends RuntimeException: these are "unchecked" exceptions. Services can throw them without
 * every method in between having to declare throws .... One central handler catches them all,
 * which is the usual Spring approach.
 */
/**
 * A refresh token can't be used: unknown, expired, already used, or its user is gone or deactivated.
 * Becomes 401 UNAUTHORIZED with one message for every case, so a caller learns nothing about
 * which tokens or users exist. The client should send the user to log in again.
 */
public class InvalidRefreshTokenException extends RuntimeException {

    public InvalidRefreshTokenException() {
        super("Invalid or expired refresh token");
    }
}
