package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.dto.response.ReportJobResponse;
import com.salik.expensemanagement.dto.response.SystemReportResponse;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.service.ReportJobService;
import com.salik.expensemanagement.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * Report endpoints. Only MANAGER and ADMIN may call them: the "/api/reports/**" rule in SecurityConfig.
 * The system report is ADMIN only: its own "/api/reports/system" rule comes before that one.
 */
@Tag(name = "Reports", description = "Monthly summaries (manager, admin) and the system report (admin)")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final ReportJobService reportJobService;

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
    @Operation(summary = "Totals for one month (manager, admin)")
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

    /**
     * POST /api/reports/expenses/monthly/generate?year=2026&month=12 → 202 ACCEPTED at once, with the new job (PENDING).
     *
     * 202 means "accepted, but not done yet": the report is built on a background report- thread.
     * The Location header says where to check on it, e.g. Location: http://localhost:8080/api/reports/jobs/6767f1...
     *
     * Same year and month rules as the monthly endpoint above (400). Report queue full → 503.
     */
    @Operation(summary = "Build the monthly report in the background: 202 with a job id (manager, admin)")
    @PostMapping("/expenses/monthly/generate")
    public ResponseEntity<ReportJobResponse> generateMonthlyReport(
            @RequestParam
            @Min(value = 2000, message = "Year must be between 2000 and 2100")
            @Max(value = 2100, message = "Year must be between 2000 and 2100") int year,
            @RequestParam
            @Min(value = 1, message = "Month must be between 1 and 12")
            @Max(value = 12, message = "Month must be between 1 and 12") int month,
            @AuthenticationPrincipal CustomUserDetails user) {
        ReportJobResponse job = reportJobService.startMonthlyJob(year, month, user);

        // The app's base URL (http://localhost:8080) + "/api/reports/jobs/{id}"
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/reports/jobs/{id}")
                .buildAndExpand(job.id())
                .toUri();
        return ResponseEntity.accepted().location(location).body(job);
    }

    /**
     * GET /api/reports/jobs/{jobId} → 200 with the job: PENDING or RUNNING (not ready yet, ask again),
     * COMPLETED (with the result) or FAILED (with a short error message). Unknown id → 404.
     */
    @Operation(summary = "Check a background report; the result is there once COMPLETED (manager, admin)")
    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<ReportJobResponse> getReportJob(@PathVariable String jobId) {
        return ResponseEntity.ok(reportJobService.getJob(jobId));
    }

    /**
     * GET /api/reports/system → 200 with the all-time overview: users by role, expenses and amounts by status,
     * top categories. ADMIN only: MANAGER or EMPLOYEE → 403; no token → 401.
     */
    @Operation(summary = "All-time totals: users by role, expenses by status, top categories (admin)")
    @GetMapping("/system")
    public ResponseEntity<SystemReportResponse> getSystemReport() {
        return ResponseEntity.ok(reportService.getSystemReport());
    }
}
