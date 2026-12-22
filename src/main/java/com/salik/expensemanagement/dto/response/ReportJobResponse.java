package com.salik.expensemanagement.dto.response;

import com.salik.expensemanagement.model.ReportStatus;

import java.time.Instant;

/**
 * A background report job, as the API returns it.
 *
 * Right after POST .../generate:
 * { "id": "6767f1...", "year": 2026, "month": 12, "status": "PENDING", "requestedBy": "6759b3...",
 *   "result": null, "errorMessage": null, "createdAt": "2026-12-22T10:00:00Z", "completedAt": null }
 *
 * Later, from GET /api/reports/jobs/{id}, once it is done:
 * { ..., "status": "COMPLETED", "result": { "totalExpenses": 25, "totalAmount": 150000.00, ... },
 *   "completedAt": "2026-12-22T10:00:00.840Z" }
 *
 * result is only set when COMPLETED, errorMessage only when FAILED.
 */
public record ReportJobResponse(
        String id,
        int year,
        int month,
        ReportStatus status,
        String requestedBy,
        MonthlySummaryResponse result,
        String errorMessage,
        Instant createdAt,
        Instant completedAt) {
}
