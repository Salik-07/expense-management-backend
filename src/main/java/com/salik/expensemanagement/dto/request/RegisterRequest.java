package com.salik.expensemanagement.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * JSON body of POST /api/auth/register.
 *
 * There is deliberately no "role" field: public registration always creates an EMPLOYEE (decision D1).
 * If a client sends "role": "ADMIN", it is simply ignored, so nobody can make themselves an admin.
 *
 * @param name     2–100 characters
 * @param email    must look like an email; trimmed and lower-cased by the service before saving
 * @param password 8–72 characters (BCrypt ignores everything after 72 bytes)
 */
public record RegisterRequest(

        @NotBlank(message = "Name is required")
        @Size(min = 2, max = 100, message = "Name must be between 2 and 100 characters")
        String name,

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 254, message = "Email must be at most 254 characters")
        String email,

        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password) {

    /**
     * Runs when the request is created from the JSON, before validation.
     * Trims name and email, so " ali@example.com " passes @Email and is stored without spaces (D12).
     * The password is left exactly as typed: spaces can be part of a password.
     */
    public RegisterRequest {
        name = name == null ? null : name.trim();
        email = email == null ? null : email.trim();
    }

    /** Records print every field in toString(); this keeps the password out of logs and error output. */
    @Override
    public String toString() {
        return "RegisterRequest[name=" + name + ", email=" + email + ", password=****]";
    }
}
