package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.SystemReportResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse.CategoryAmount;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Turns all users and all expenses into the admin's system report, using Java Streams.
 *
 * Pure calculation, like ExpenseSummaryCalculator: lists go in, the report comes out, no database.
 * So the unit test can feed it hand-made lists with known numbers.
 */
@Component
public class SystemReportCalculator {

    /** How many categories topCategories lists at most. */
    static final int TOP_CATEGORIES = 5;

    public SystemReportResponse summarize(List<User> users, List<Expense> expenses) {
        // Users by role: [Ali EMPLOYEE, Sara MANAGER, Bob EMPLOYEE] → { EMPLOYEE: 2, MANAGER: 1, ADMIN: 0 }
        Map<Role, Long> usersByRole = zeroForEach(Role.class, 0L);
        usersByRole.putAll(users.stream()
                .collect(Collectors.groupingBy(User::getRole, Collectors.counting())));

        // Expenses by status: how many in each status, e.g. { PENDING: 12, APPROVED: 230, ... }
        Map<ExpenseStatus, Long> expensesByStatus = zeroForEach(ExpenseStatus.class, 0L);
        expensesByStatus.putAll(expenses.stream()
                .collect(Collectors.groupingBy(Expense::getStatus, Collectors.counting())));

        // Amount by status: the money in each status, added up as BigDecimal from 0
        Map<ExpenseStatus, BigDecimal> amountByStatus = zeroForEach(ExpenseStatus.class, BigDecimal.ZERO);
        amountByStatus.putAll(expenses.stream()
                .collect(Collectors.groupingBy(Expense::getStatus,
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add))));
        amountByStatus.replaceAll((status, amount) -> twoDecimals(amount));

        // Top categories: add up each category (CANCELLED left out), sort biggest first, keep the first 5
        //   { TRAVEL: 610000, FOOD: 240000, OTHER: 5000 } → [TRAVEL 610000.00, FOOD 240000.00, OTHER 5000.00]
        List<CategoryAmount> topCategories = expenses.stream()
                .filter(e -> e.getStatus() != ExpenseStatus.CANCELLED)
                .collect(Collectors.groupingBy(Expense::getCategory,
                        () -> new EnumMap<>(ExpenseCategory.class),
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)))
                .entrySet().stream()
                .map(entry -> new CategoryAmount(entry.getKey(), twoDecimals(entry.getValue())))
                .sorted(Comparator.comparing(CategoryAmount::amount).reversed()) // biggest first; a tie keeps enum order
                .limit(TOP_CATEGORIES)
                .toList();

        return new SystemReportResponse(usersByRole, expensesByStatus, amountByStatus, topCategories);
    }

    /**
     * A map with every value of the enum set to the same starting value, in the enum's order:
     * zeroForEach(Role.class, 0L) → { EMPLOYEE: 0, MANAGER: 0, ADMIN: 0 }.
     * So a role or status with nothing in it still shows up as 0 instead of being missing.
     */
    private static <K extends Enum<K>, V> Map<K, V> zeroForEach(Class<K> type, V zero) {
        Map<K, V> map = new EnumMap<>(type);
        Arrays.stream(type.getEnumConstants()).forEach(key -> map.put(key, zero));
        return map;
    }

    /** 1500 → 1500.00, so money always shows 2 decimals. */
    private static BigDecimal twoDecimals(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
