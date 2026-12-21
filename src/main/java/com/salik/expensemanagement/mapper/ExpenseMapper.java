package com.salik.expensemanagement.mapper;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.request.UpdateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.model.Expense;
import org.springframework.stereotype.Component;

/**
 * Converts between the Expense document (what MongoDB stores) and the expense DTOs (what the API
 * receives and returns).
 *
 * It only copies fields. Rules such as "new expenses are PENDING" or "submittedBy comes from the
 * login token" belong to ExpenseService.
 */
@Component
public class ExpenseMapper {

    /**
     * A new Expense with only the fields the employee filled in. The service then sets the
     * system fields: status, submittedBy and createdAt.
     */
    public Expense toEntity(CreateExpenseRequest request) {
        Expense expense = new Expense();
        expense.setTitle(request.title());
        expense.setDescription(request.description());
        expense.setAmount(request.amount());
        expense.setCategory(request.category());
        expense.setExpenseDate(request.expenseDate());
        return expense;
    }

    /**
     * Copies the new values of the five editable fields onto an existing Expense (PUT).
     * Everything else (id, status, owner, dates, review fields, version) is left untouched.
     */
    public void updateEntity(Expense expense, UpdateExpenseRequest request) {
        expense.setTitle(request.title());
        expense.setDescription(request.description());
        expense.setAmount(request.amount());
        expense.setCategory(request.category());
        expense.setExpenseDate(request.expenseDate());
    }

    // Turns the saved document into the JSON response.
    public ExpenseResponse toResponse(Expense expense) {
        return new ExpenseResponse(
                expense.getId(),
                expense.getTitle(),
                expense.getDescription(),
                expense.getAmount(),
                expense.getCategory(),
                expense.getExpenseDate(),
                expense.getStatus(),
                expense.getSubmittedBy(),
                expense.getReviewedBy(),
                expense.getReviewedAt(),
                expense.getCreatedAt(),
                expense.getRejectionReason());
    }
}
