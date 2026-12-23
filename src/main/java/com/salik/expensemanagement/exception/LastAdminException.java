package com.salik.expensemanagement.exception;

/**
 * An admin action would leave the system with no active admin, e.g. demoting the only admin to MANAGER.
 * Becomes 409 CONFLICT.
 *
 * Why block it: only an admin can create managers and admins or change roles. With no active admin
 * left, nobody could manage users any more through the API.
 */
public class LastAdminException extends RuntimeException {

    public LastAdminException() {
        super("At least one active admin must remain");
    }
}
