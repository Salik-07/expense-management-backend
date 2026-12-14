package com.salik.expensemanagement.exception;

/*
 * extends RuntimeException: these are "unchecked" exceptions. Services can throw them without
 * every method in between having to declare throws .... One central handler catches them all,
 * which is the usual Spring approach.
 */
/**
 * A search range makes no sense, e.g. "from" is after "to", or minAmount is greater than maxAmount.
 * Becomes 400 BAD REQUEST.
 */
public class InvalidDateRangeException extends RuntimeException {

    /** Example: "'from' must be before or equal to 'to'" */
    public InvalidDateRangeException(String message) {
        super(message);
    }
}
