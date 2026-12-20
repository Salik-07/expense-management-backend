package com.salik.expensemanagement.dto.response;

import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An expense as the API returns it. Every Instant is written as UTC text, e.g. "2026-12-08T09:30:00Z".
 *
 * Example (a new expense, not reviewed yet, so the review fields are null):
 * {
 *   "id": "6759b3c4d5e6f7a8b9c00201",
 *   "title": "Client Meeting Travel",
 *   "description": "Taxi fare for client meeting",
 *   "amount": 2500.00,
 *   "category": "TRAVEL",
 *   "expenseDate": "2026-12-08T09:30:00Z",
 *   "status": "PENDING",
 *   "submittedBy": "6759a1f2c3b4a5d6e7f80101",
 *   "reviewedBy": null,
 *   "reviewedAt": null,
 *   "createdAt": "2026-12-09T08:00:00Z",
 *   "rejectionReason": null
 * }
 *
 * The internal "version" field (optimistic locking) is left out: clients don't need it.
 */
public record ExpenseResponse(
        String id,
        String title,
        String description,
        BigDecimal amount,
        ExpenseCategory category,
        Instant expenseDate,
        ExpenseStatus status,
        String submittedBy,
        String reviewedBy,
        Instant reviewedAt,
        Instant createdAt,
        String rejectionReason) {
}
