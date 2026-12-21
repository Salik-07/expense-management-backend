package com.salik.expensemanagement.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * JSON body of PATCH /api/expenses/{id}/reject: { "reason": "Receipt is missing" }
 * The reason is required, so the employee always learns why their expense was rejected.
 */
public record RejectExpenseRequest(

        @NotBlank(message = "Rejection reason is required")
        @Size(max = 500, message = "Rejection reason must be at most 500 characters")
        String reason) {

    /** Trims the reason, so "   " counts as missing and is refused with 400. */
    public RejectExpenseRequest {
        reason = reason == null ? null : reason.trim();
    }
}
