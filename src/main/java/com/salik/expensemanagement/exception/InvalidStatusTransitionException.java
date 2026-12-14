package com.salik.expensemanagement.exception;

/*
 * extends RuntimeException: these are "unchecked" exceptions. Services can throw them without
 * every method in between having to declare throws .... One central handler catches them all,
 * which is the usual Spring approach.
 */
/**
 * An action is not allowed in the expense's current status,
 * e.g. approving an APPROVED expense or updating a CANCELLED one.
 * Becomes 409 CONFLICT (decision D3).
 */
public class InvalidStatusTransitionException extends RuntimeException {

    /** Example: "Cannot approve an expense with status APPROVED" */
    public InvalidStatusTransitionException(String message) {
        super(message);
    }
}
