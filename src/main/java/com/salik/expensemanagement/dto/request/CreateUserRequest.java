package com.salik.expensemanagement.dto.request;

import com.salik.expensemanagement.model.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * JSON body of POST /api/admin/users: an admin creates an account with any role.
 * This is the only way to create a MANAGER or ADMIN; public registration always makes an EMPLOYEE.
 *
 * Example:
 * {
 *   "name": "Sara Ahmed",
 *   "email": "sara@example.com",
 *   "password": "TempPass#2026",
 *   "role": "MANAGER"
 * }
 *
 * Same rules as registration for name, email and password, plus a required role.
 */
public record CreateUserRequest(

        @NotBlank(message = "Name is required")
        @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 254, message = "Email must be at most 254 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password,

        @NotNull(message = "Role is required")
        Role role) {

    /** Trims name and email before validation, like RegisterRequest. The password is kept exactly as typed. */
    public CreateUserRequest {
        name = name == null ? null : name.trim();
        email = email == null ? null : email.trim();
    }

    /** Keeps the password out of logs and error output. */
    @Override
    public String toString() {
        return "CreateUserRequest[name=" + name + ", email=" + email + ", password=****, role=" + role + "]";
    }
}
