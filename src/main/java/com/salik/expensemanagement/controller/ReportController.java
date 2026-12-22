package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.service.ReportService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Report endpoints. Only MANAGER and ADMIN may call them: the "/api/reports/**" rule in SecurityConfig.
 */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    /**
     * GET /api/reports/expenses/monthly?year=2026&month=12 → 200 with the month's summary.
     *
     * Errors:
     *   - month=13 → 400 { "month": "Month must be between 1 and 12" }; year=1500 → 400 the same for year
     *   - year or month missing → 400 "Required parameter 'year' is not present."
     *   - month=abc → 400 { "month": "Must be a whole number, e.g. 12" }
     *   - no token → 401; EMPLOYEE → 403
     *
     */
    @GetMapping("/expenses/monthly")
    public ResponseEntity<MonthlySummaryResponse> getMonthlySummary(
            @RequestParam
            @Min(value = 2000, message = "Year must be between 2000 and 2100")
            @Max(value = 2100, message = "Year must be between 2000 and 2100") int year,
            @RequestParam
            @Min(value = 1, message = "Month must be between 1 and 12")
            @Max(value = 12, message = "Month must be between 1 and 12") int month) {
        return ResponseEntity.ok(reportService.getMonthlySummary(year, month));
    }
}
