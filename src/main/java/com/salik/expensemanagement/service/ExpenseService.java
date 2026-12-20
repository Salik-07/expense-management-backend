package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.mapper.ExpenseMapper;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
}
