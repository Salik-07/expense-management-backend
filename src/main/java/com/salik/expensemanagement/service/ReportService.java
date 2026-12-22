package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.util.DateRangeUtil;
import com.salik.expensemanagement.util.DateRangeUtil.DateRange;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Builds expense reports. Three steps for the monthly summary:
 *   1. year + month → UTC range, e.g. 2026-12 → [2026-12-01T00:00:00Z, 2027-01-01T00:00:00Z)
 *   2. one database query for the expenses whose expenseDate is in that range
 *   3. the calculator turns that list into the summary with Java Streams
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSummaryCalculator summaryCalculator;

    /** An empty month is not an error: it returns zeros and an empty categorySummary. */
    public MonthlySummaryResponse getMonthlySummary(int year, int month) {
        DateRange range = DateRangeUtil.ofMonth(year, month);
        List<Expense> expenses = expenseRepository.findByExpenseDateRange(range.from(), range.to());

        MonthlySummaryResponse summary = summaryCalculator.summarize(year, month, expenses);
        log.info("Monthly summary generated. year={}, month={}, expenses={}", year, month, summary.totalExpenses());
        return summary;
    }
}
