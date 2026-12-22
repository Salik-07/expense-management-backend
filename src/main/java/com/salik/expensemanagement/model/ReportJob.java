package com.salik.expensemanagement.model;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One background report request, stored in the "report_jobs" collection (D10).
 *
 * Why store it: the request answers 202 at once, before the report exists. The job is where the
 * worker thread leaves the outcome, and where the client picks it up later (GET /api/reports/jobs/{id}).
 *
 * Example of a finished job:
 * {
 *   "_id": "6767f1...", "year": 2026, "month": 12, "status": "COMPLETED",
 *   "requestedBy": "6759b3...", "result": { "totalExpenses": 25, "totalAmount": 150000.00, ... },
 *   "createdAt": "2026-12-22T10:00:00.000Z", "completedAt": "2026-12-22T10:00:00.840Z"
 * }
 */
@Document(collection = "report_jobs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ReportJob {

    @Id
    private String id;

    /** The month the report is for. */
    private int year;
    private int month;

    private ReportStatus status;

    /** The user who asked for it (users._id). */
    private String requestedBy;

    /**
     * The summary, only once COMPLETED; null before that.
     * The same object the normal monthly endpoint returns, saved as a nested document.
     */
    private MonthlySummaryResponse result;

    /** A short message, only when FAILED. Never the exception's details. */
    private String errorMessage;

    /**
     * When the job was requested. Also an automatic clean-up rule (a TTL index, like
     * RefreshToken.expiresAt): MongoDB deletes each job 30 days after its createdAt, so old
     * reports don't pile up forever.
     *
     * Example: a job created on 1 December at 10:00 is deleted by MongoDB around 31 December, 10:00.
     * Asking for it after that gives 404; the client can simply generate the report again.
     */
    @Indexed(expireAfter = "30d")
    private Instant createdAt;

    /** When it became COMPLETED or FAILED. completedAt - createdAt = how long the report took. */
    private Instant completedAt;
}
