package com.salik.expensemanagement.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/**
 * JSON body of POST /api/auth/login.
 *
 * Only checks that both fields are present and the email looks like an email.
 * Whether they are correct is checked by the AuthenticationManager.
 */
public record LoginRequest(

        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        String email,

        @NotBlank(message = "Password is required")
        String password) {

    /** Trims the email, so " ali@example.com " passes @Email. The password is left exactly as typed. */
    public LoginRequest {
        email = email == null ? null : email.trim();
    }

    /** Keeps the password out of logs and error output. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=****]";
    }
}
