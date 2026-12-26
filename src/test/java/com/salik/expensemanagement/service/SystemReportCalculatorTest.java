package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.SystemReportResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse.CategoryAmount;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Unit tests for SystemReportCalculator: hand-made lists with known numbers go in, no database needed.
 *
 * Amounts are compared with isEqualTo on purpose: BigDecimal equals also checks the decimals,
 * so new BigDecimal("58000.00") only matches if the result really has 2 decimals.
 */
class SystemReportCalculatorTest {

    private final SystemReportCalculator calculator = new SystemReportCalculator();

    @Test
    void summarize_knownNumbers_countsUsersAndExpensesAndAddsUpAmounts() {
        List<User> users = List.of(user(Role.EMPLOYEE), user(Role.EMPLOYEE), user(Role.MANAGER), user(Role.ADMIN));
        List<Expense> expenses = List.of(
                expense("50000", ExpenseCategory.TRAVEL, ExpenseStatus.APPROVED),
                expense("8000", ExpenseCategory.ACCOMMODATION, ExpenseStatus.APPROVED),
                expense("30000", ExpenseCategory.TRAINING, ExpenseStatus.REJECTED),
                expense("2500.50", ExpenseCategory.FOOD, ExpenseStatus.PENDING),
                expense("1000", ExpenseCategory.TRAVEL, ExpenseStatus.PENDING),
                expense("999", ExpenseCategory.OTHER, ExpenseStatus.CANCELLED));

        SystemReportResponse report = calculator.summarize(users, expenses);

        // containsExactly also checks the order: the enum's order
        assertThat(report.usersByRole()).containsExactly(
                entry(Role.EMPLOYEE, 2L), entry(Role.MANAGER, 1L), entry(Role.ADMIN, 1L));
        assertThat(report.expensesByStatus()).containsExactly(
                entry(ExpenseStatus.PENDING, 2L), entry(ExpenseStatus.APPROVED, 2L),
                entry(ExpenseStatus.REJECTED, 1L), entry(ExpenseStatus.CANCELLED, 1L));
        assertThat(report.amountByStatus()).containsExactly(
                entry(ExpenseStatus.PENDING, new BigDecimal("3500.50")),
                entry(ExpenseStatus.APPROVED, new BigDecimal("58000.00")),
                entry(ExpenseStatus.REJECTED, new BigDecimal("30000.00")),
                entry(ExpenseStatus.CANCELLED, new BigDecimal("999.00")));
        // Biggest first; the CANCELLED OTHER 999 is left out of the top categories
        assertThat(report.topCategories()).containsExactly(
                new CategoryAmount(ExpenseCategory.TRAVEL, new BigDecimal("51000.00")),
                new CategoryAmount(ExpenseCategory.TRAINING, new BigDecimal("30000.00")),
                new CategoryAmount(ExpenseCategory.ACCOMMODATION, new BigDecimal("8000.00")),
                new CategoryAmount(ExpenseCategory.FOOD, new BigDecimal("2500.50")));
    }

    @Test
    void summarize_sixCategories_keepsOnlyTheFiveBiggest() {
        List<Expense> expenses = List.of(
                expense("100", ExpenseCategory.OTHER, ExpenseStatus.PENDING), // the smallest: cut off
                expense("600", ExpenseCategory.TRAVEL, ExpenseStatus.APPROVED),
                expense("500", ExpenseCategory.FOOD, ExpenseStatus.APPROVED),
                expense("400", ExpenseCategory.ACCOMMODATION, ExpenseStatus.APPROVED),
                expense("300", ExpenseCategory.OFFICE_SUPPLIES, ExpenseStatus.APPROVED),
                expense("200", ExpenseCategory.TRAINING, ExpenseStatus.APPROVED));

        SystemReportResponse report = calculator.summarize(List.of(), expenses);

        assertThat(report.topCategories()).hasSize(SystemReportCalculator.TOP_CATEGORIES);
        assertThat(report.topCategories()).extracting(CategoryAmount::category).containsExactly(
                ExpenseCategory.TRAVEL, ExpenseCategory.FOOD, ExpenseCategory.ACCOMMODATION,
                ExpenseCategory.OFFICE_SUPPLIES, ExpenseCategory.TRAINING);
    }

    @Test
    void summarize_nothingAtAll_listsEveryRoleAndStatusWithZeros() {
        SystemReportResponse report = calculator.summarize(List.of(), List.of());

        assertThat(report.usersByRole()).containsExactly(
                entry(Role.EMPLOYEE, 0L), entry(Role.MANAGER, 0L), entry(Role.ADMIN, 0L));
        assertThat(report.expensesByStatus()).containsOnlyKeys(ExpenseStatus.values()).allSatisfy(
                (status, count) -> assertThat(count).isZero());
        assertThat(report.amountByStatus()).containsOnlyKeys(ExpenseStatus.values()).allSatisfy(
                (status, amount) -> assertThat(amount).isEqualTo(new BigDecimal("0.00")));
        assertThat(report.topCategories()).isEmpty();
    }

    private static User user(Role role) {
        return new User(null, "Test User", role + "@example.com", "$2a$10$hash", role, true,
                Instant.parse("2026-12-01T00:00:00Z"));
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
