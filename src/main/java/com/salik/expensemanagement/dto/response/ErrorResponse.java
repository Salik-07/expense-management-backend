package com.salik.expensemanagement.dto.response;

import org.springframework.http.HttpStatus;

import java.time.Instant;

/*
 * Why a record: a short Java class for data. You list the fields once, and Java creates the
 * constructor, the getters, equals and toString. It's a good fit for response DTOs, and it's
 * why we don't need Lombok here.
 */
/**
 * The JSON body of every error response (except validation errors, which return a field → message map).
 *
 * Example:
 * {
 *   "timestamp": "2026-12-08T10:15:30Z",
 *   "status": 404,
 *   "error": "Not Found",
 *   "message": "Expense not found with id 6759b2e1...",
 *   "path": "/api/expenses/6759b2e1..."
 * }
 *
 * @param timestamp when the error happened (UTC)
 * @param status    HTTP status code, e.g. 404
 * @param error     standard name of that status, e.g. "Not Found"
 * @param message   what went wrong, safe to show to the client (never internal details)
 * @param path      the URL that was called
 */
public record ErrorResponse(Instant timestamp, int status, String error, String message, String path) {

    /**
     * Builds an error for the given status, e.g. ErrorResponse.of(HttpStatus.NOT_FOUND, message, path).
     * It fills in the timestamp (Instant.now()) and the status name ("Not Found") for you,
     * so callers can't mismatch the number and the name, like 404 with "Bad Request".
     */
    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), message, path);
    }
}
