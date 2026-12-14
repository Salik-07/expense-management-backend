package com.salik.expensemanagement.exception;

/*
 * extends RuntimeException: these are "unchecked" exceptions. Services can throw them without
 * every method in between having to declare throws .... One central handler catches them all,
 * which is the usual Spring approach.
 */
/**
 * Someone tried to register (or an admin tried to create) an account with an email that is already used.
 * Becomes 409 CONFLICT.
 * The email itself is left out of the message, so it never ends up in logs.
 */
public class DuplicateEmailException extends RuntimeException {

    public DuplicateEmailException() {
        super("An account with this email already exists");
    }
}
