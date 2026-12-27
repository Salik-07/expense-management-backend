package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.dto.request.UpdateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.exception.InvalidDateRangeException;
import com.salik.expensemanagement.exception.InvalidStatusTransitionException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.ExpenseMapper;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Business rules for expenses. The only class that talks to ExpenseRepository.
 *
 * Every method receives the logged-in user (CustomUserDetails) from the controller, so the rules
 * can use their id and role, e.g. "submittedBy is always the logged-in user".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseMapper expenseMapper;

    /**
     * Saves a new expense for the logged-in employee.
     *
     * The employee's fields come from the request; the system fields are set here, never from the request:
     *   - status      = PENDING (waiting for a manager)
     *   - submittedBy = the logged-in user's id, taken from the token
     *   - createdAt   = now (UTC)
     */
    public ExpenseResponse create(CreateExpenseRequest request, CustomUserDetails user) {
        Expense expense = expenseMapper.toEntity(request);
        expense.setStatus(ExpenseStatus.PENDING);
        expense.setSubmittedBy(user.getId());
        // MongoDB dates keep milliseconds only. Cutting the rest off now means the create response shows
        // exactly what later reads show (…08:00:00.123Z), not a longer time that "changes" later.
        expense.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));

        Expense saved = expenseRepository.save(expense); // MongoDB generates the id
        log.info("Expense created. expenseId={}, userId={}, category={}",
                saved.getId(), user.getId(), saved.getCategory());
        return expenseMapper.toResponse(saved);
    }

    /** The logged-in user's own expenses, one page at a time (page, size and sort come from the URL). */
    public PageResponse<ExpenseResponse> getMyExpenses(CustomUserDetails user, Pageable pageable) {
        Page<Expense> page = expenseRepository.findBySubmittedBy(user.getId(), pageable);
        return PageResponse.from(page.map(expenseMapper::toResponse));
    }

    /**
     * The review queue for managers and admins: every PENDING expense from every employee,
     * one page at a time, oldest first by default.
     */
    public PageResponse<ExpenseResponse> getPendingExpenses(Pageable pageable) {
        Page<Expense> page = expenseRepository.findByStatus(ExpenseStatus.PENDING, pageable);
        return PageResponse.from(page.map(expenseMapper::toResponse));
    }

    /**
     * Search with optional filters (GET /api/expenses?status=...&category=...), one page at a time.
     * Employees only ever see their own expenses, whatever filters they send; managers and admins
     * search everyone's.
     * A range that can never match (from after to, minAmount above maxAmount) → 400, not an empty page.
     */
    public PageResponse<ExpenseResponse> search(ExpenseFilter filter, CustomUserDetails user, Pageable pageable) {
        validateRanges(filter);
        String submittedBy = isReviewer(user) ? null : user.getId(); // null = no owner condition
        Page<Expense> page = expenseRepository.search(filter, submittedBy, pageable);
        return PageResponse.from(page.map(expenseMapper::toResponse));
    }

    /**
     * One expense by id.
     *   - It doesn't exist                         → ResourceNotFoundException → 404
     *   - An employee opens someone else's expense → AccessDeniedException → 403
     *   - Managers and admins may open any expense
     */
    public ExpenseResponse getById(String id, CustomUserDetails user) {
        Expense expense = findExpense(id);
        ensureCanView(expense, user);
        return expenseMapper.toResponse(expense);
    }

    /**
     * The owner edits their expense while it is still waiting for review. Checked in this order:
     *   1. It doesn't exist                → 404
     *   2. The user isn't its owner        → 403 (before the status check, so a stranger learns nothing about it)
     *   3. It isn't PENDING any more       → 409, e.g. "Cannot update an expense with status APPROVED"
     * Only the five editable fields change; status, owner, dates and review fields stay as they are.
     */
    public ExpenseResponse update(String id, UpdateExpenseRequest request, CustomUserDetails user) {
        Expense expense = findExpense(id);
        ensureOwner(expense, user);
        ensurePending(expense, "update");

        expenseMapper.updateEntity(expense, request);
        Expense saved = expenseRepository.save(expense);
        log.info("Expense updated. expenseId={}, userId={}", saved.getId(), user.getId());
        return expenseMapper.toResponse(saved);
    }

    /**
     * The owner withdraws an expense that hasn't been reviewed yet: PENDING → CANCELLED.
     * Same checks, in the same order, as update: 404, then not the owner → 403, then not PENDING → 409.
     * The expense is kept (not deleted), so its history stays visible.
     */
    public ExpenseResponse cancel(String id, CustomUserDetails user) {
        Expense expense = findExpense(id);
        ensureOwner(expense, user);
        ensurePending(expense, "cancel");

        expense.setStatus(ExpenseStatus.CANCELLED);
        Expense saved = expenseRepository.save(expense);
        log.info("Expense cancelled. expenseId={}, userId={}", saved.getId(), user.getId());
        return expenseMapper.toResponse(saved);
    }

    /**
     * A manager or admin approves an expense: PENDING → APPROVED, and records who reviewed it and when.
     * Checked in this order:
     *   1. It doesn't exist                       → 404
     *   2. It is the reviewer's own expense       → 403 (nobody approves their own spending)
     *   3. It isn't PENDING any more              → 409, e.g. "Cannot approve an expense with status APPROVED"
     *   4. Another reviewer saved it first        → 409, see below
     * Employees never get here: the URL rule in SecurityConfig refuses them first (403).
     *
     * Two managers at the same moment (step 4) is handled in three places:
     *
     * 1. The marker: the version field in Expense, marked with @Version.
     *    It tells Spring Data to check the version on every save.
     *
     * 2. Where the error is thrown: the expenseRepository.save(expense) line below (and the same line in reject).
     *    Think of version as a counter on the expense that goes up by 1 every time it's saved.
     *    When a manager saves, Spring asks: "Is the counter still the number I saw when I read it?"
     *      - Yes → save it and add 1 to the counter.
     *      - No  → someone else saved it in the meantime, so refuse: save() throws
     *              OptimisticLockingFailureException → 409.
     *
     *    Example: Sara and Bob open the same expense at the same moment.
     *
     *      Time  Sara                                Bob                                    Counter in MongoDB
     *      1     reads the expense, sees counter 0   reads the expense, sees counter 0      0
     *      2     clicks Approve.                                                            1
     *            Counter is still 0? Yes → saved
     *      3                                         clicks Reject.                         1
     *                                                Counter is still 0? No, it's 1 → refused
     *      4     gets 200                            gets 409 "changed by someone else"
     *
     *    Without the counter, Bob's reject would simply replace Sara's approval, and nobody would notice.
     *
     *    The "is the counter still 0?" question happens inside expenseRepository.save(). Spring Data asks it
     *    for us because the field has @Version, so we didn't write that check ourselves.
     *
     * 3. Where it becomes a 409: handleConcurrentUpdate in GlobalExceptionHandler catches
     *    OptimisticLockingFailureException, logs a warning and answers
     *    409 "This record was changed by someone else. Reload it and try again".
     */
    public ExpenseResponse approve(String id, CustomUserDetails reviewer) {
        Expense expense = findExpense(id);
        ensureNotOwnExpense(expense, reviewer);
        ensurePending(expense, "approve");

        expense.setStatus(ExpenseStatus.APPROVED);
        markReviewed(expense, reviewer);
        Expense saved = expenseRepository.save(expense);
        log.info("Expense approved. expenseId={}, reviewerId={}", saved.getId(), reviewer.getId());
        return expenseMapper.toResponse(saved);
    }

    /**
     * A manager or admin rejects an expense: PENDING → REJECTED, with the reason, the reviewer and the time.
     * Same checks, in the same order, as approve (including the 409 when another reviewer saved it first).
     * A blank reason never gets here: it is refused with 400
     * by the validation on RejectExpenseRequest.
     */
    public ExpenseResponse reject(String id, String reason, CustomUserDetails reviewer) {
        Expense expense = findExpense(id);
        ensureNotOwnExpense(expense, reviewer);
        ensurePending(expense, "reject");

        expense.setStatus(ExpenseStatus.REJECTED);
        expense.setRejectionReason(reason);
        markReviewed(expense, reviewer);
        Expense saved = expenseRepository.save(expense);
        // Only ids: the reason is free text typed by a person, so it stays out of the logs.
        log.info("Expense rejected. expenseId={}, reviewerId={}", saved.getId(), reviewer.getId());
        return expenseMapper.toResponse(saved);
    }

    /**
     * An admin deletes an expense for good, whatever its status. ADMIN only (SecurityConfig).
     * Unknown id → 404.
     *
     * This is a real delete: the expense is gone from MongoDB, so it also drops out of the reports.
     * It's meant for removing mistakes, such as a duplicate or a test entry. An employee who changes
     * their mind cancels instead, which keeps the expense and its history.
     *
     * If a manager approves or rejects it at the same moment, the delete is refused with 409.
     * It's the same version counter that stops two managers clashing (see approve above): every
     * expense has a counter that goes up by 1 on each save.
     *
     *   Time  Admin (deleting)                         Manager (approving)            Counter
     *   1     opens the expense, sees counter 0        opens it too, sees counter 0   0
     *   2                                              clicks Approve → saved         1
     *   3     clicks Delete: "delete it only if the
     *         counter is still 0" → it's 1, refused    →  409                         1
     *
     * Why that's good: the admin decided to delete a pending expense, but it has just been approved.
     * Without the check, the admin would silently delete an approved expense they never saw.
     * The 409 says "this changed, reload and look again".
     *
     * Spring Data does the "is the counter still 0?" check inside expenseRepository.delete(expense),
     * because the field has @Version, and GlobalExceptionHandler turns the refusal into the 409.
     */
    public void delete(String id, CustomUserDetails admin) {
        Expense expense = findExpense(id);
        expenseRepository.delete(expense);
        log.info("Expense deleted. expenseId={}, status={}, adminId={}", id, expense.getStatus(), admin.getId());
    }

    // ---------- shared rules ----------

    private Expense findExpense(String id) {
        return expenseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", id));
    }

    private static void validateRanges(ExpenseFilter filter) {
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new InvalidDateRangeException("'from' must be before or equal to 'to'");
        }
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new InvalidDateRangeException("'minAmount' must be less than or equal to 'maxAmount'");
        }
    }

    /** The owner may view their expense; managers and admins may view any expense. */
    private void ensureCanView(Expense expense, CustomUserDetails user) {
        if (!isOwner(expense, user) && !isReviewer(user)) {
            log.warn("Expense access denied. expenseId={}, userId={}", expense.getId(), user.getId());
            throw new AccessDeniedException("Not the owner of this expense");
        }
    }

    /** Only the employee who submitted the expense may change it → otherwise 403. */
    private void ensureOwner(Expense expense, CustomUserDetails user) {
        if (!isOwner(expense, user)) {
            log.warn("Expense change denied: not the owner. expenseId={}, userId={}", expense.getId(), user.getId());
            throw new AccessDeniedException("Not the owner of this expense");
        }
    }

    /**
     * The one "PENDING only" rule, shared by every action that needs it (update, cancel, approve
     * and reject) → otherwise 409, e.g. "Cannot update an expense with status APPROVED".
     */
    private void ensurePending(Expense expense, String action) {
        if (expense.getStatus() != ExpenseStatus.PENDING) {
            throw new InvalidStatusTransitionException(
                    "Cannot " + action + " an expense with status " + expense.getStatus());
        }
    }

    /**
     * No self-review. Only employees can submit expenses, but a user's role can change later
     * (e.g. an employee is promoted to manager), so a reviewer may still find their own expense in the queue.
     */
    private void ensureNotOwnExpense(Expense expense, CustomUserDetails reviewer) {
        if (isOwner(expense, reviewer)) {
            log.warn("Expense review denied: own expense. expenseId={}, userId={}", expense.getId(), reviewer.getId());
            throw new AccessDeniedException("You cannot review your own expense");
        }
    }

    /** Stamps who reviewed the expense and when (milliseconds only, like createdAt). */
    private static void markReviewed(Expense expense, CustomUserDetails reviewer) {
        expense.setReviewedBy(reviewer.getId());
        expense.setReviewedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
    }

    /** Managers and admins review expenses, and may see everyone's. */
    private static boolean isReviewer(CustomUserDetails user) {
        return user.getRole() == Role.MANAGER || user.getRole() == Role.ADMIN;
    }

    private static boolean isOwner(Expense expense, CustomUserDetails user) {
        return expense.getSubmittedBy().equals(user.getId());
    }
}
