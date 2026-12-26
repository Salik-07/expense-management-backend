package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ReportService: the repository is a mock, the calculator is the real one.
 */
@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private ExpenseRepository expenseRepository;

    @Mock
    private UserRepository userRepository;

    private ReportService reportService;

    @BeforeEach
    void setUp() {
        reportService = new ReportService(expenseRepository, new ExpenseSummaryCalculator(), userRepository,
                new SystemReportCalculator());
    }

    @Test
    void getMonthlySummary_queriesTheUtcMonthAndSummarizesWhatItFinds() {
        // Only answers for exactly [2026-12-01T00:00Z, 2027-01-01T00:00Z); any other range gets an empty list
        when(expenseRepository.findByExpenseDateRange(
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z")))
                .thenReturn(List.of(expense("2500", ExpenseStatus.APPROVED), expense("1000", ExpenseStatus.PENDING)));

        MonthlySummaryResponse summary = reportService.getMonthlySummary(2026, 12);

        assertThat(summary.year()).isEqualTo(2026);
        assertThat(summary.month()).isEqualTo(12);
        assertThat(summary.totalExpenses()).isEqualTo(2);
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("3500.00"));
        assertThat(summary.approvedAmount()).isEqualTo(new BigDecimal("2500.00"));
        assertThat(summary.pendingAmount()).isEqualTo(new BigDecimal("1000.00"));
    }

    @Test
    void getMonthlySummary_emptyMonth_returnsZerosNotAnError() {
        when(expenseRepository.findByExpenseDateRange(
                Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-07-01T00:00:00Z")))
                .thenReturn(List.of());

        MonthlySummaryResponse summary = reportService.getMonthlySummary(2026, 6);

        assertThat(summary.totalExpenses()).isZero();
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(summary.categorySummary()).isEmpty();
    }

    @Test
    void getSystemReport_summarizesEveryUserAndEveryExpense() {
        when(userRepository.findAll()).thenReturn(List.of(
                new User("u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.EMPLOYEE, true, Instant.now()),
                new User("u2", "System Admin", "admin@example.com", "$2a$10$hash", Role.ADMIN, true, Instant.now())));
        when(expenseRepository.findAll()).thenReturn(List.of(expense("2500", ExpenseStatus.APPROVED)));

        SystemReportResponse report = reportService.getSystemReport();

        assertThat(report.usersByRole()).containsEntry(Role.EMPLOYEE, 1L).containsEntry(Role.ADMIN, 1L);
        assertThat(report.expensesByStatus()).containsEntry(ExpenseStatus.APPROVED, 1L);
        assertThat(report.amountByStatus()).containsEntry(ExpenseStatus.APPROVED, new BigDecimal("2500.00"));
    }

    private static Expense expense(String amount, ExpenseStatus status) {
        Expense expense = new Expense();
        expense.setTitle("Expense");
        expense.setAmount(new BigDecimal(amount));
        expense.setCategory(ExpenseCategory.TRAVEL);
        expense.setStatus(status);
        expense.setExpenseDate(Instant.parse("2026-12-10T10:00:00Z"));
        return expense;
    }
}
