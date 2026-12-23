package com.salik.expensemanagement.dto.request;

import com.salik.expensemanagement.model.Role;
import jakarta.validation.constraints.NotNull;

/**
 * JSON body of PATCH /api/admin/users/{id}/role.
 *
 * Example: { "role": "MANAGER" }
 */
public record ChangeRoleRequest(

        @NotNull(message = "Role is required")
        Role role) {
}
