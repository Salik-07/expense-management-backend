package com.salik.expensemanagement.dto.request;

import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The optional search filters of GET /api/expenses, e.g. ?status=APPROVED&category=TRAVEL.
 *
 * Every field may be null, meaning "don't filter on this". The filters that are given are combined
 * with AND: the result only contains expenses that match all of them.
 *
 *   status, category      exact match
 *   from, to              expenseDate (when the money was spent) between from and to, both included
 *   minAmount, maxAmount  amount between minAmount and maxAmount, both included
 */
public record ExpenseFilter(
        ExpenseStatus status,
        ExpenseCategory category,
        Instant from,
        Instant to,
        BigDecimal minAmount,
        BigDecimal maxAmount) {
}
