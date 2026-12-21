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
 * JSON body of PUT /api/expenses/{id}: the new values for the fields an employee may edit.
 *
 * PUT replaces the whole expense, so all fields are sent again, with the same rules as when
 * creating it (a field left out would become empty). Example: fixing a wrong amount means sending
 * the title, category and date again too, unchanged.
 *
 * The same five fields as CreateExpenseRequest, and nothing else: status, submittedBy, createdAt and
 * the review fields can't be changed here. A client that sends them anyway is simply ignored.
 *
 * A separate record from CreateExpenseRequest (as in the guide), so create and update can get
 * different rules later without affecting each other.
 */
public record UpdateExpenseRequest(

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

    /** Same trimming as CreateExpenseRequest: "   " is a missing title, an empty description becomes null. */
    public UpdateExpenseRequest {
        title = title == null ? null : title.trim();
        description = description == null || description.isBlank() ? null : description.trim();
    }
}
