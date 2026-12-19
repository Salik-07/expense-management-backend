package com.salik.expensemanagement.dto.response;

/**
 * Returned by a successful login.
 *
 * Example:
 * {
 *   "token": "eyJhbGciOiJIUzI1NiJ9...",
 *   "tokenType": "Bearer",
 *   "expiresIn": 3600,
 *   "refreshToken": "q3Jx...Vw"
 * }
 *
 * @param token        the JWT; the client sends it back as "Authorization: Bearer <token>"
 * @param tokenType    always "Bearer": whoever holds ("bears") the token is let in, so keep it secret
 * @param expiresIn    seconds until the token stops working
 * @param refreshToken sent to POST /api/auth/refresh for a new token pair when the token expires (D16)
 */
public record LoginResponse(String token, String tokenType, long expiresIn, String refreshToken) {

    public static LoginResponse bearer(String token, long expiresIn, String refreshToken) {
        return new LoginResponse(token, "Bearer", expiresIn, refreshToken);
    }
}
