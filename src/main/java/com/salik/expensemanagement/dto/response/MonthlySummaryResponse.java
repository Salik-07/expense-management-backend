package com.salik.expensemanagement.dto.response;

import com.salik.expensemanagement.model.ExpenseCategory;

import java.math.BigDecimal;
import java.util.Map;

/**
 * The monthly expense summary, in the shape the brief shows:
 * {
 *   "year": 2026,
 *   "month": 12,
 *   "totalExpenses": 25,
 *   "totalAmount": 150000.00,
 *   "approvedAmount": 100000.00,
 *   "rejectedAmount": 20000.00,
 *   "pendingAmount": 30000.00,
 *   "categorySummary": { "TRAVEL": 50000.00, "FOOD": 25000.00, "TRAINING": 30000.00 }
 * }
 *
 * CANCELLED expenses are left out, so approved + rejected + pending = total.
 * categorySummary only lists the categories that have expenses that month; an empty month gives {}.
 */
public record MonthlySummaryResponse(
        int year,
        int month,
        long totalExpenses,
        BigDecimal totalAmount,
        BigDecimal approvedAmount,
        BigDecimal rejectedAmount,
        BigDecimal pendingAmount,
        Map<ExpenseCategory, BigDecimal> categorySummary) {
}
