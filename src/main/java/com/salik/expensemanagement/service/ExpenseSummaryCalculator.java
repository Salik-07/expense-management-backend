package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Turns one month's expenses into the monthly summary, using Java Streams.
 *
 * Pure calculation: a list goes in, a summary comes out. It never touches the database, so:
 *   - both the normal report (Step 4.2) and the background report (Step 4.3) reuse it
 *
 * Rules:
 *   - CANCELLED expenses are left out of every number: they were withdrawn, not spent
 *   - so approved + rejected + pending = total
 *   - money is always returned with 2 decimals, e.g. 1500 → 1500.00
 */
@Component
public class ExpenseSummaryCalculator {

    /** Which expenses count towards the summary: everything except CANCELLED. */
    private static final Predicate<Expense> NOT_CANCELLED = e -> e.getStatus() != ExpenseStatus.CANCELLED;

    public MonthlySummaryResponse summarize(int year, int month, List<Expense> expenses) {
        // Count expenses: keep the ones that count, then count them
        long totalExpenses = expenses.stream()
                .filter(NOT_CANCELLED)
                .count();

        // Calculate total amounts, and filter by status for the three status totals
        BigDecimal totalAmount = sum(expenses.stream().filter(NOT_CANCELLED));
        BigDecimal approvedAmount = sum(expenses.stream().filter(e -> e.getStatus() == ExpenseStatus.APPROVED));
        BigDecimal rejectedAmount = sum(expenses.stream().filter(e -> e.getStatus() == ExpenseStatus.REJECTED));
        BigDecimal pendingAmount = sum(expenses.stream().filter(e -> e.getStatus() == ExpenseStatus.PENDING));

        // Group expenses by category and add up each group's amounts:
        //   [TRAVEL 900, FOOD 1500, TRAVEL 2000] → { TRAVEL: 2900.00, FOOD: 1500.00 }
        //   - groupingBy(Expense::getCategory, ...) puts each expense into the group of its category
        //   - EnumMap keeps the categories in the enum's order (TRAVEL, FOOD, ...), so the JSON order is fixed
        //   - reducing(ZERO, getAmount, add) adds up the amounts inside each group, starting from 0
        Map<ExpenseCategory, BigDecimal> categorySummary = expenses.stream()
                .filter(NOT_CANCELLED)
                .collect(Collectors.groupingBy(
                        Expense::getCategory,
                        () -> new EnumMap<>(ExpenseCategory.class),
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)));
        categorySummary.replaceAll((category, amount) -> twoDecimals(amount));

        return new MonthlySummaryResponse(year, month, totalExpenses,
                totalAmount, approvedAmount, rejectedAmount, pendingAmount, categorySummary);
    }

    /**
     * Adds up the amounts: [900, 1500, 2000] → 4400.00. An empty stream gives 0.00.
     * Always BigDecimal::add starting from ZERO, never double: 0.1 + 0.2 in double is 0.30000000000000004.
     */
    private static BigDecimal sum(Stream<Expense> expenses) {
        return twoDecimals(expenses
                .map(Expense::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /**
     * 1500 → 1500.00. Amounts never have more than 2 decimals (validated on create and update),
     * so this only adds zeros; it never really rounds.
     */
    private static BigDecimal twoDecimals(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
