package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Unit tests for ExpenseSummaryCalculator: a hand-made list with known numbers goes in, no database needed.
 *
 * Amounts are compared with isEqualTo on purpose: BigDecimal equals also checks the decimals,
 * so new BigDecimal("150000.50") only matches if the result really has 2 decimals.
 */
class ExpenseSummaryCalculatorTest {

    private final ExpenseSummaryCalculator calculator = new ExpenseSummaryCalculator();

    @Test
    void summarize_knownNumbers_countsTotalsStatusAmountsAndCategories() {
        List<Expense> expenses = List.of(
                expense("50000", ExpenseCategory.TRAVEL, ExpenseStatus.APPROVED),
                expense("50000", ExpenseCategory.TRAINING, ExpenseStatus.APPROVED),
                expense("20000", ExpenseCategory.TRAVEL, ExpenseStatus.REJECTED),
                expense("25000", ExpenseCategory.FOOD, ExpenseStatus.PENDING),
                expense("5000.50", ExpenseCategory.FOOD, ExpenseStatus.PENDING));

        MonthlySummaryResponse summary = calculator.summarize(2026, 12, expenses);

        assertThat(summary.year()).isEqualTo(2026);
        assertThat(summary.month()).isEqualTo(12);
        assertThat(summary.totalExpenses()).isEqualTo(5);
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("150000.50"));
        assertThat(summary.approvedAmount()).isEqualTo(new BigDecimal("100000.00"));
        assertThat(summary.rejectedAmount()).isEqualTo(new BigDecimal("20000.00"));
        assertThat(summary.pendingAmount()).isEqualTo(new BigDecimal("30000.50"));
        assertThat(summary.approvedAmount().add(summary.rejectedAmount()).add(summary.pendingAmount()))
                .isEqualTo(summary.totalAmount());
        // containsExactly also checks the order: the enum's order, TRAVEL before FOOD before TRAINING
        assertThat(summary.categorySummary()).containsExactly(
                entry(ExpenseCategory.TRAVEL, new BigDecimal("70000.00")),
                entry(ExpenseCategory.FOOD, new BigDecimal("30000.50")),
                entry(ExpenseCategory.TRAINING, new BigDecimal("50000.00")));
    }

    @Test
    void summarize_cancelledExpenses_areLeftOutOfEveryNumber() {
        List<Expense> expenses = List.of(
                expense("1000", ExpenseCategory.FOOD, ExpenseStatus.APPROVED),
                expense("99999", ExpenseCategory.OTHER, ExpenseStatus.CANCELLED));

        MonthlySummaryResponse summary = calculator.summarize(2026, 12, expenses);

        assertThat(summary.totalExpenses()).isEqualTo(1);
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(summary.categorySummary()).containsOnlyKeys(ExpenseCategory.FOOD);
    }

    @Test
    void summarize_emptyMonth_returnsZerosAndAnEmptyCategorySummary() {
        MonthlySummaryResponse summary = calculator.summarize(2026, 6, List.of());

        assertThat(summary.totalExpenses()).isZero();
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(summary.approvedAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(summary.rejectedAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(summary.pendingAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(summary.categorySummary()).isEmpty();
    }

    private static Expense expense(String amount, ExpenseCategory category, ExpenseStatus status) {
        Expense expense = new Expense();
        expense.setTitle("Expense");
        expense.setAmount(new BigDecimal(amount));
        expense.setCategory(category);
        expense.setStatus(status);
        expense.setExpenseDate(Instant.parse("2026-12-10T10:00:00Z"));
        return expense;
    }
}
