package com.salik.expensemanagement.model;

/**
 * Where a background report job is.
 *
 * PENDING → RUNNING → COMPLETED or FAILED.
 *   - PENDING: saved by the request, waiting for a free report- thread
 *   - RUNNING: a report- thread is working on it
 *   - COMPLETED: the result is ready
 *   - FAILED: something went wrong; the job holds a short error message
 *
 * COMPLETED and FAILED are final.
 */
public enum ReportStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED
}
