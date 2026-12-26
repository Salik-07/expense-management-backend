package com.salik.expensemanagement.dto.response;

import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * The admin's all-time overview of the whole system (GET /api/reports/system).
 *
 * Example:
 * {
 *   "usersByRole": { "EMPLOYEE": 42, "MANAGER": 5, "ADMIN": 1 },
 *   "expensesByStatus": { "PENDING": 12, "APPROVED": 230, "REJECTED": 19, "CANCELLED": 7 },
 *   "amountByStatus": { "PENDING": 84000.00, "APPROVED": 1250000.00, "REJECTED": 96000.00, "CANCELLED": 12000.00 },
 *   "topCategories": [ { "category": "TRAVEL", "amount": 610000.00 }, { "category": "FOOD", "amount": 240000.00 } ]
 * }
 *
 * - usersByRole, expensesByStatus and amountByStatus always list every role or status, with 0 when there are none
 * - topCategories: the categories with the most money spent, biggest first, at most 5;
 *   CANCELLED expenses are left out, like in the monthly summary
 */
public record SystemReportResponse(
        Map<Role, Long> usersByRole,
        Map<ExpenseStatus, Long> expensesByStatus,
        Map<ExpenseStatus, BigDecimal> amountByStatus,
        List<CategoryAmount> topCategories) {

    /** One line of topCategories, e.g. { "category": "TRAVEL", "amount": 610000.00 }. */
    public record CategoryAmount(ExpenseCategory category, BigDecimal amount) {
    }
}
