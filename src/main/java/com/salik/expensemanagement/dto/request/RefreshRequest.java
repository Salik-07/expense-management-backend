package com.salik.expensemanagement.dto.request;

import jakarta.validation.constraints.NotBlank;

/**
 * JSON body of POST /api/auth/refresh and POST /api/auth/logout: { "refreshToken": "q3Jx...Vw" }
 */
public record RefreshRequest(

        @NotBlank(message = "Refresh token is required")
        String refreshToken) {

    /** Keeps the token out of logs and error output: whoever has it can get new access tokens. */
    @Override
    public String toString() {
        return "RefreshRequest[refreshToken=****]";
    }
}
