package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.dto.request.RejectExpenseRequest;
import com.salik.expensemanagement.dto.request.UpdateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.service.ExpenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;

/**
 * Expense endpoints. Who may call each one is decided by the URL rules in SecurityConfig
 * (e.g. only EMPLOYEE may POST /api/expenses); rules about a specific expense live in ExpenseService.
 *
 * The @AuthenticationPrincipal parameter is the logged-in user that JwtAuthenticationFilter put
 * in the SecurityContext.
 */
@Tag(name = "Expenses", description = "Submit, review and search expenses")
@RestController
@RequestMapping("/api/expenses")
@RequiredArgsConstructor
public class ExpenseController {

    private final ExpenseService expenseService;

    /**
     * POST /api/expenses → 201 CREATED with the new expense (status PENDING).
     * Invalid fields → 400 (field map); no token → 401; not an EMPLOYEE → 403.
     *
     * The Location header holds the new expense's URL, e.g. Location: http://localhost:8080/api/expenses/6759b3c4...
     * This is the REST convention for 201: "it was created, and here is where to find it".
     */
    @Operation(summary = "Submit an expense (employee); it starts as PENDING")
    @PostMapping
    public ResponseEntity<ExpenseResponse> create(@Valid @RequestBody CreateExpenseRequest request,
                                                  @AuthenticationPrincipal CustomUserDetails user) {
        ExpenseResponse created = expenseService.create(request, user);

        // The current URL (/api/expenses) + "/{id}"
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * GET /api/expenses?status=APPROVED&category=TRAVEL&from=2026-12-01T00:00:00Z&to=2026-12-31T23:59:59Z
     *                  &minAmount=1000&maxAmount=10000&page=0&size=20
     * → 200 with one page of the expenses that match every filter that is given. Every filter is optional.
     * Any logged-in role may call it; employees only get their own expenses (ExpenseService).
     *
     * Spring turns each text value into its Java type: "APPROVED" → ExpenseStatus,
     * "2026-12-01T00:00:00Z" → Instant, "1000" → BigDecimal.
     * No ?sort → newest expenseDate first (when the money was spent).
     */
    @Operation(summary = "Search expenses; every filter is optional (employees: only their own)")
    @GetMapping
    public PageResponse<ExpenseResponse> search(
            @RequestParam(required = false) ExpenseStatus status,
            @RequestParam(required = false) ExpenseCategory category,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @AuthenticationPrincipal CustomUserDetails user,
            @ParameterObject @SortDefault(sort = "expenseDate", direction = Sort.Direction.DESC) Pageable pageable) {
        ExpenseFilter filter = new ExpenseFilter(status, category, from, to, minAmount, maxAmount);
        return expenseService.search(filter, user, pageable);
    }

    /**
     * GET /api/expenses/my?page=0&size=20&sort=createdAt,desc → 200 with one page of the
     * logged-in employee's expenses. EMPLOYEE only (SecurityConfig).
     *
     * Spring reads page, size and sort from the URL into the Pageable.
     *   - No ?sort → newest first (set by @SortDefault).
     *   - No ?size → 20 per page, never more than 100 (set in application.properties).
     * Why not @PageableDefault? It would also change the page size to 10.
     */
    @Operation(summary = "Your own expenses, newest first (employee)")
    @GetMapping("/my")
    public PageResponse<ExpenseResponse> getMyExpenses(
            @AuthenticationPrincipal CustomUserDetails user,
            @ParameterObject @SortDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return expenseService.getMyExpenses(user, pageable);
    }

    /**
     * GET /api/expenses/pending?page=0&size=20 → 200 with one page of PENDING expenses from all employees.
     * MANAGER and ADMIN only (SecurityConfig).
     *
     * No ?sort → oldest first, so whoever waited longest is reviewed first.
     * "/pending" doesn't clash with "/{id}": Spring picks the exact path before the {id} pattern.
     */
    @Operation(summary = "Expenses waiting for review, oldest first (manager, admin)")
    @GetMapping("/pending")
    public PageResponse<ExpenseResponse> getPendingExpenses(
            @ParameterObject @SortDefault(sort = "createdAt", direction = Sort.Direction.ASC) Pageable pageable) {
        return expenseService.getPendingExpenses(pageable);
    }

    /**
     * GET /api/expenses/{id} → 200 with the expense.
     * Unknown id → 404; an employee asking for someone else's expense → 403. Any logged-in role
     * may call this URL; the "own expense" rule is in ExpenseService.
     */
    @Operation(summary = "One expense (employees: only their own)")
    @GetMapping("/{id}")
    public ExpenseResponse getById(@PathVariable String id, @AuthenticationPrincipal CustomUserDetails user) {
        return expenseService.getById(id, user);
    }

    /**
     * PUT /api/expenses/{id} → 200 with the updated expense. EMPLOYEE only (SecurityConfig).
     * Invalid fields → 400; unknown id → 404; not the owner → 403; not PENDING any more → 409.
     */
    @Operation(summary = "Edit your expense, only while PENDING (employee)")
    @PutMapping("/{id}")
    public ExpenseResponse update(@PathVariable String id,
                                  @Valid @RequestBody UpdateExpenseRequest request,
                                  @AuthenticationPrincipal CustomUserDetails user) {
        return expenseService.update(id, request, user);
    }

    /**
     * PATCH /api/expenses/{id}/cancel → 200 with the expense, now CANCELLED. EMPLOYEE only (SecurityConfig).
     * No body needed. Unknown id → 404; not the owner → 403; not PENDING any more → 409.
     * PATCH, not PUT: it changes one thing (the status), it doesn't replace the expense.
     */
    @Operation(summary = "Cancel your expense, only while PENDING (employee)")
    @PatchMapping("/{id}/cancel")
    public ExpenseResponse cancel(@PathVariable String id, @AuthenticationPrincipal CustomUserDetails user) {
        return expenseService.cancel(id, user);
    }

    /**
     * PATCH /api/expenses/{id}/approve → 200 with the expense, now APPROVED. MANAGER and ADMIN only (SecurityConfig).
     * No body needed. Unknown id → 404; the reviewer's own expense → 403; not PENDING any more → 409.
     */
    @Operation(summary = "Approve an expense (manager, admin; never your own)")
    @PatchMapping("/{id}/approve")
    public ExpenseResponse approve(@PathVariable String id, @AuthenticationPrincipal CustomUserDetails user) {
        return expenseService.approve(id, user);
    }

    /**
     * PATCH /api/expenses/{id}/reject with { "reason": "Receipt is missing" } → 200 with the expense, now REJECTED.
     * MANAGER and ADMIN only (SecurityConfig).
     * Missing or blank reason → 400; unknown id → 404; the reviewer's own expense → 403; not PENDING any more → 409.
     */
    @Operation(summary = "Reject an expense with a reason (manager, admin; never your own)")
    @PatchMapping("/{id}/reject")
    public ExpenseResponse reject(@PathVariable String id,
                                  @Valid @RequestBody RejectExpenseRequest request,
                                  @AuthenticationPrincipal CustomUserDetails user) {
        return expenseService.reject(id, request.reason(), user);
    }

    /**
     * DELETE /api/expenses/{id} → 204 NO CONTENT (deleted; there is nothing to send back). ADMIN only (SecurityConfig).
     * Unknown id → 404; a manager or employee → 403, refused by the URL rule before reaching this method.
     */
    @Operation(summary = "Delete an expense for good, in any status (admin)")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id, @AuthenticationPrincipal CustomUserDetails user) {
        expenseService.delete(id, user);
        return ResponseEntity.noContent().build();
    }
}
