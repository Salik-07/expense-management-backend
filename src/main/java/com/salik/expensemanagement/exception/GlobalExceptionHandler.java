package com.salik.expensemanagement.exception;

import com.salik.expensemanagement.dto.response.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Turns exceptions thrown by controllers and services into clean JSON error responses,
 * so no method has to build error responses itself.
 *
 * Each @ExceptionHandler method below says "when this exception happens, answer like this".
 * Spring picks the most specific matching handler; the last one catches everything else.
 *
 * Note: errors raised by the security filters (missing/invalid token → 401, wrong role → 403) happen
 * before a controller is reached, so they never come here. They get their own handlers in Step 2.4.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // ---------- 400 BAD REQUEST ----------

    /**
     * A @Valid request body failed validation. Returns a field → message map, as the brief shows:
     * { "amount": "Amount must be greater than zero", "category": "Category is required" }
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleBodyValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> errors.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        log.warn("Validation failed. fields={}", errors.keySet()); // field names only, never the values
        return ResponseEntity.badRequest().body(errors);
    }

    /**
     * A validated request parameter failed, e.g. ?month=13 with @Max(12). Same field → message map.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Map<String, String>> handleParameterValidation(HandlerMethodValidationException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            result.getResolvableErrors().stream().findFirst()
                    .ifPresent(error -> errors.putIfAbsent(name, error.getDefaultMessage()));
        });
        log.warn("Validation failed. parameters={}", errors.keySet());
        return ResponseEntity.badRequest().body(errors);
    }

    /**
     * A URL value has the wrong type. Same parameter → message map as validation errors, saying what it should be:
     *   ?status=DONE      → { "status": "Must be one of: PENDING, APPROVED, REJECTED, CANCELLED" }
     *   ?from=yesterday   → { "from": "Must be a UTC date-time, e.g. 2026-12-08T09:30:00Z" }
     *   ?minAmount=abc    → { "minAmount": "Must be a number, e.g. 2500.00" }
     *   ?month=abc        → { "month": "Must be a whole number, e.g. 12" }
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        log.warn("Bad request parameter. parameter={}", ex.getName()); // the name only, never the value
        return ResponseEntity.badRequest().body(Map.of(ex.getName(), expectedValue(ex.getRequiredType())));
    }

    /**
     * Jackson couldn't turn the body into the request object. Two cases:
     *
     * 1. A field has a value of the wrong kind. We say which field, and what it should be, in the
     *    same field → message format as validation errors:
     *      "category": "PIZZA"         → { "category": "Must be one of: TRAVEL, FOOD, ACCOMMODATION, ..." }
     *      "amount": "abc"             → { "amount": "Must be a number, e.g. 2500.00" }
     *      "expenseDate": "10/12/2026" → { "expenseDate": "Must be a UTC date-time, e.g. 2026-12-08T09:30:00Z" }
     *    Jackson's exception (MismatchedInputException) knows the field's name and its Java type.
     *
     * 2. The body isn't valid JSON at all (e.g. a missing quote or brace): there is no field to
     *    point at, so the general "Malformed JSON" message.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        MismatchedInputException badValue = findMismatchedInput(ex);
        String field = badValue == null ? "" : fieldName(badValue);

        if (!field.isEmpty()) {
            log.warn("Invalid value in request body. field={}", field); // the field name only, never the value
            return ResponseEntity.badRequest().body(Map.of(field, expectedValue(badValue.getTargetType())));
        }
        log.warn("Unreadable request body on {}", request.getRequestURI());
        return build(HttpStatus.BAD_REQUEST, "Malformed JSON or invalid field value", request);
    }

    /** A search range makes no sense, e.g. from > to or minAmount > maxAmount. */
    @ExceptionHandler(InvalidDateRangeException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRange(InvalidDateRangeException ex,
                                                           HttpServletRequest request) {
        log.warn("Invalid range: {}", ex.getMessage());
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    // ---------- 401 UNAUTHORIZED ----------

    /**
     * Login failed: unknown email, wrong password or deactivated account.
     * All get the same message, so nobody can find out which emails have an account (D13).
     * The email is not logged; the exception type says what went wrong.
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErrorResponse> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        log.warn("Login failed: {}", ex.getClass().getSimpleName());
        return build(HttpStatus.UNAUTHORIZED, "Invalid email or password", request);
    }

    /** Refresh token unknown, expired, already used, or its user is gone or deactivated. */
    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException ex,
                                                                   HttpServletRequest request) {
        log.warn("Refresh rejected");
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request);
    }

    // ---------- 403 FORBIDDEN ----------

    /**
     * A service refused the action, e.g. an employee opening someone else's expense (D4)
     * or a manager approving their own (D8). From Phase 3 services throw AccessDeniedException.
     * Without this handler the catch-all below would turn it into a 500.
     * (A role refused by a URL rule never reaches here: RestAccessDeniedHandler answers that one.)
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access denied on {}", request.getRequestURI());
        return build(HttpStatus.FORBIDDEN, "You do not have permission to perform this action", request);
    }

    // ---------- 404 NOT FOUND ----------

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        log.warn(ex.getMessage());
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    // ---------- 409 CONFLICT ----------

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateEmail(DuplicateEmailException ex, HttpServletRequest request) {
        log.warn("Duplicate email rejected");
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /** The user has expense history; deactivate instead of delete. UserService already logged it. */
    @ExceptionHandler(UserHasExpensesException.class)
    public ResponseEntity<ErrorResponse> handleUserHasExpenses(UserHasExpensesException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /** Would leave no active admin, e.g. demoting the only admin. UserService already logged who and why. */
    @ExceptionHandler(LastAdminException.class)
    public ResponseEntity<ErrorResponse> handleLastAdmin(LastAdminException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /**
     * MongoDB's unique index refused a duplicate. Catches the rare case where two requests pass the
     * "email already used?" check at the same moment and both try to insert.
     */
    @ExceptionHandler(DuplicateKeyException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateKey(DuplicateKeyException ex, HttpServletRequest request) {
        log.warn("Duplicate key rejected by MongoDB on {}", request.getRequestURI());
        return build(HttpStatus.CONFLICT, "A record with the same unique value already exists", request);
    }

    @ExceptionHandler(InvalidStatusTransitionException.class)
    public ResponseEntity<ErrorResponse> handleInvalidTransition(InvalidStatusTransitionException ex,
                                                                HttpServletRequest request) {
        log.warn(ex.getMessage());
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /** Two people changed the same expense at the same moment (@Version on Expense). The second one loses. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleConcurrentUpdate(OptimisticLockingFailureException ex,
                                                               HttpServletRequest request) {
        log.warn("Concurrent update rejected on {}", request.getRequestURI());
        return build(HttpStatus.CONFLICT, "This record was changed by someone else. Reload it and try again", request);
    }

    /**
     * The report thread pool is full (4 threads busy and 50 reports waiting), so a new report was refused.
     * 503 SERVICE UNAVAILABLE means "busy right now, try again later"; it is not the client's fault.
     */
    @ExceptionHandler(TaskRejectedException.class)
    public ResponseEntity<ErrorResponse> handleQueueFull(TaskRejectedException ex, HttpServletRequest request) {
        log.warn("Background task rejected on {}: the queue is full", request.getRequestURI());
        return build(HttpStatus.SERVICE_UNAVAILABLE, "Too many reports are being generated. Try again later", request);
    }

    // ---------- Everything else ----------

    /**
     * The catch-all. Two kinds of exception end up here:
     *  1. Spring's own web errors (unknown URL → 404, wrong HTTP method → 405, missing parameter → 400...).
     *     They already know their status code, so we keep it and only change the JSON shape to ours.
     *  2. Real bugs. Logged with the full stack trace; the client only gets a generic 500 message,
     *     never internal details.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        if (ex instanceof org.springframework.web.ErrorResponse springError) {
            HttpStatus status = HttpStatus.valueOf(springError.getStatusCode().value());
            String message = springError.getBody().getDetail() != null
                    ? springError.getBody().getDetail()
                    : status.getReasonPhrase();
            log.warn("Request failed with {} on {}", status.value(), request.getRequestURI());
            return build(status, message, request);
        }
        log.error("Unexpected error on {}", request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", request);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, request.getRequestURI()));
    }

    // ---------- Helpers for handleUnreadableBody (expectedValue is also used by handleTypeMismatch) ----------

    /** Spring wraps Jackson's exception; walk down the "caused by" chain to find it. Null if there is none. */
    private static MismatchedInputException findMismatchedInput(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof MismatchedInputException mismatch) {
                return mismatch;
            }
        }
        return null;
    }

    /** The field's name from Jackson's path, e.g. "category". Nested fields are joined with dots. */
    private static String fieldName(MismatchedInputException ex) {
        return ex.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull) // list positions have no name
                .collect(Collectors.joining("."));
    }

    /** What the field should contain, based on its Java type. Enums list their values. */
    private static String expectedValue(Class<?> type) {
        if (type == null) {
            return "Invalid value";
        }
        if (type.isEnum()) {
            return "Must be one of: " + Arrays.stream(type.getEnumConstants())
                    .map(String::valueOf)
                    .collect(Collectors.joining(", "));
        }
        if (type == Instant.class) {
            return "Must be a UTC date-time, e.g. 2026-12-08T09:30:00Z";
        }
        if (type == boolean.class || type == Boolean.class) {
            return "Must be true or false";
        }
        if (type == int.class || type == Integer.class || type == long.class || type == Long.class) {
            return "Must be a whole number, e.g. 12";
        }
        if (Number.class.isAssignableFrom(type)) {
            return "Must be a number, e.g. 2500.00";
        }
        return "Invalid value";
    }
}
