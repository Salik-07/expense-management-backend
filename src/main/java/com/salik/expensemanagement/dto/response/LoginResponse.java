package com.salik.expensemanagement.dto.response;

/**
 * Returned by a successful login.
 *
 * Example:
 * {
 *   "token": "eyJhbGciOiJIUzI1NiJ9...",
 *   "tokenType": "Bearer",
 *   "expiresIn": 3600
 * }
 *
 * @param token     the JWT; the client sends it back as "Authorization: Bearer <token>"
 * @param tokenType always "Bearer": whoever holds ("bears") the token is let in, so keep it secret
 * @param expiresIn seconds until the token stops working
 */
public record LoginResponse(String token, String tokenType, long expiresIn) {

    public static LoginResponse bearer(String token, long expiresIn) {
        return new LoginResponse(token, "Bearer", expiresIn);
    }
}
