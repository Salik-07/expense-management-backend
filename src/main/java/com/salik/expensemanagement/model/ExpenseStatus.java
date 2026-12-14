package com.salik.expensemanagement.model;

/**
 * Where an expense is in its review.
 * New expenses start as PENDING; APPROVED, REJECTED and CANCELLED are final.
 */
public enum ExpenseStatus {
    PENDING,
    APPROVED,
    REJECTED,
    CANCELLED
}
