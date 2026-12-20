package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.dto.response.PageResponse;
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
        expense.setCreatedAt(Instant.now());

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
     * One expense by id.
     *   - It doesn't exist                         → ResourceNotFoundException → 404
     *   - An employee opens someone else's expense → AccessDeniedException → 403 (D4)
     *   - Managers and admins may open any expense (D7: no teams)
     */
    public ExpenseResponse getById(String id, CustomUserDetails user) {
        Expense expense = findExpense(id);
        ensureCanView(expense, user);
        return expenseMapper.toResponse(expense);
    }

    // ---------- shared rules ----------

    private Expense findExpense(String id) {
        return expenseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Expense", id));
    }

    /** The owner may view their expense; managers and admins may view any expense. */
    private void ensureCanView(Expense expense, CustomUserDetails user) {
        boolean isOwner = expense.getSubmittedBy().equals(user.getId());
        boolean isReviewer = user.getRole() == Role.MANAGER || user.getRole() == Role.ADMIN;

        if (!isOwner && !isReviewer) {
            log.warn("Expense access denied. expenseId={}, userId={}", expense.getId(), user.getId());
            throw new AccessDeniedException("Not the owner of this expense");
        }
    }
}
