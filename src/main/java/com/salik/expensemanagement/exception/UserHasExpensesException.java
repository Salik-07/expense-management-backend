package com.salik.expensemanagement.exception;

/**
 * An admin tried to delete a user who submitted or reviewed expenses.
 * Becomes 409 CONFLICT.
 *
 * Why block it: those expenses point to the user's id (submittedBy, reviewedBy). Deleting the user
 * would leave them pointing to nobody and lose who spent or approved the money. Deactivating keeps
 * the history and still stops the user from logging in.
 */
public class UserHasExpensesException extends RuntimeException {

    public UserHasExpensesException() {
        super("This user has submitted or reviewed expenses. Deactivate the user instead");
    }
}
