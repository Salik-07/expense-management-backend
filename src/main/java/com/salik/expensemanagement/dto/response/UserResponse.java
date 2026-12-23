package com.salik.expensemanagement.dto.response;

import com.salik.expensemanagement.model.Role;

import java.time.Instant;

/**
 * A user as the API returns it. There is no password field at all, so the password (or its hash)
 * can never appear in a response, whatever happens.
 *
 * Example:
 * {
 *   "id": "6759a1f2c3b4a5d6e7f80101",
 *   "name": "Ali Khan",
 *   "email": "ali@example.com",
 *   "role": "EMPLOYEE",
 *   "active": true,
 *   "createdAt": "2026-12-08T10:15:30Z"
 * }
 *
 * active = false means the account is deactivated: the user can no longer log in.
 */
public record UserResponse(String id, String name, String email, Role role, boolean active, Instant createdAt) {
}
