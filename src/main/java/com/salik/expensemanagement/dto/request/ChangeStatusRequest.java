package com.salik.expensemanagement.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * JSON body of PATCH /api/admin/users/{id}/status.
 *
 * Examples: { "active": false } deactivates, { "active": true } reactivates.
 *
 * Why Boolean and not boolean: a plain boolean can't be empty, so a body of {} would quietly
 * become false and deactivate the user by mistake. With Boolean, a missing value is null,
 * and @NotNull answers 400 instead.
 */
public record ChangeStatusRequest(

        @NotNull(message = "Active is required (true or false)")
        Boolean active) {
}
