package com.salik.expensemanagement.dto.request;

import com.salik.expensemanagement.model.ExpenseCategory;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * JSON body of POST /api/expenses: only the fields the employee fills in.
 *
 * Example:
 * {
 *   "title": "Client Meeting Travel",
 *   "description": "Taxi fare for client meeting",
 *   "amount": 2500.00,
 *   "category": "TRAVEL",
 *   "expenseDate": "2026-12-08T09:30:00Z"
 * }
 *
 * There are no status, submittedBy or createdAt fields: the server sets those, so nobody can
 * submit an expense as already APPROVED, or in someone else's name.
 *
 * @param title       what it was for; required, at most 100 characters
 * @param description optional details, at most 500 characters
 * @param amount      greater than zero, at most 2 decimal places (cents): 2500.50 is fine, 2500.505 is not
 * @param category    one of TRAVEL, FOOD, ACCOMMODATION, OFFICE_SUPPLIES, TRAINING, OTHER
 * @param expenseDate when the money was spent (UTC); today or earlier, never in the future
 */
public record CreateExpenseRequest(

        @NotBlank(message = "Title is required")
        @Size(max = 100, message = "Title must be at most 100 characters")
        String title,

        @Size(max = 500, message = "Description must be at most 500 characters")
        String description,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 12, fraction = 2,
                message = "Amount must have at most 12 digits before the decimal point and 2 after it")
        BigDecimal amount,

        @NotNull(message = "Category is required")
        ExpenseCategory category,

        @NotNull(message = "Expense date is required")
        @PastOrPresent(message = "Expense date cannot be in the future")
        Instant expenseDate) {

    /**
     * Runs when the request is created from the JSON, before validation.
     * Trims title and description, so "   " counts as a missing title. An empty description is
     * stored as null (no description) instead of "".
     */
    public CreateExpenseRequest {
        title = title == null ? null : title.trim();
        description = description == null || description.isBlank() ? null : description.trim();
    }
}
