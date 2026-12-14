package com.salik.expensemanagement.exception;

/*
 * extends RuntimeException: these are "unchecked" exceptions. Services can throw them without
 * every method in between having to declare throws .... One central handler catches them all,
 * which is the usual Spring approach.
 */
/**
 * Something the client asked for does not exist, e.g. an unknown expense or user id.
 * Becomes 404 NOT FOUND.
 */
public class ResourceNotFoundException extends RuntimeException {

    /** Example: new ResourceNotFoundException("Expense", "6759b2e1") → "Expense not found with id 6759b2e1" */
    public ResourceNotFoundException(String resourceName, String id) {
        super(resourceName + " not found with id " + id);
    }
}
