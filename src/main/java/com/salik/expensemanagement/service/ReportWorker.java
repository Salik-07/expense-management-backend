package com.salik.expensemanagement.service;

import com.salik.expensemanagement.config.AsyncConfig;
import com.salik.expensemanagement.model.ReportJob;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.repository.ReportJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Builds a report job's result on a background "report-" thread.
 *
 * Why a separate bean: think of the proxy as a receptionist Spring puts in front of ReportWorker.
 *
 *   Called from another bean, it goes through the receptionist (works):
 *     reportWorker.generateMonthly(jobId);   // in ReportJobService, another class
 *     1. reportWorker is not really this ReportWorker: Spring hands out the receptionist (the proxy).
 *     2. The receptionist sees @Async on the method and passes the work to a report- thread.
 *     3. It returns at once, so the request can answer 202 straight away.
 *     4. A moment later, report-1 runs the real generateMonthly.
 *
 *   Called from inside this class, it skips the receptionist (does not work):
 *     generateMonthly(jobId);                // same as this.generateMonthly(jobId)
 *     1. "this" is the real object, not the receptionist.
 *     2. So nobody sees @Async.
 *     3. The method runs right there, on the request's thread: the request waits for the whole report.
 *
 * Who calls whom (always one way):
 *   ReportJobService  →  ReportWorker  →  ReportService
 *   (starts the job)     (report- thread)  (builds the summary)
 *   - ReportJobService saves a PENDING job and calls generateMonthly(jobId) through the proxy.
 *   - The worker reuses ReportService.getMonthlySummary, so the summary code is not duplicated.
 *   - ReportService never calls the worker: if two beans need each other, Spring refuses to start.
 *     That is why starting a job lives in ReportJobService and not in ReportService.
 *
 * The flow for one job: PENDING → RUNNING → COMPLETED (with the result) or FAILED (with a short message).
 *
 * Two rules for background threads:
 *   - Only ids and plain values come in, never the logged-in user: the login lives on the request's
 *     thread and does not follow the work into the pool.
 *   - Errors are caught here. The client already got 202, so GlobalExceptionHandler can't answer for
 *     them; instead the job is marked FAILED and the error is logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportWorker {

    private final ReportJobRepository reportJobRepository;
    private final ReportService reportService;

    /**
     * Runs the monthly report for one saved job. Returns at once to the caller; the work runs on a report- thread.
     * The year and month are read from the job itself.
     */
    @Async(AsyncConfig.REPORT_EXECUTOR)
    public void generateMonthly(String jobId) {
        Optional<ReportJob> found = reportJobRepository.findById(jobId);
        if (found.isEmpty()) {
            log.warn("Report job not found, nothing to generate. jobId={}", jobId);
            return;
        }
        ReportJob job = found.get();

        long start = System.currentTimeMillis();
        log.info("Report generation started. jobId={}, year={}, month={}", jobId, job.getYear(), job.getMonth());
        job.setStatus(ReportStatus.RUNNING);
        reportJobRepository.save(job);

        try {
            job.setResult(reportService.getMonthlySummary(job.getYear(), job.getMonth()));
            job.setStatus(ReportStatus.COMPLETED);
            log.info("Report generation completed. jobId={}, durationMs={}", jobId, System.currentTimeMillis() - start);
        } catch (Exception ex) {
            job.setStatus(ReportStatus.FAILED);
            job.setErrorMessage("Report generation failed"); // the client sees this; the details stay in the log
            log.error("Report generation failed. jobId={}, durationMs={}", jobId, System.currentTimeMillis() - start, ex);
        }

        job.setCompletedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS)); // MongoDB keeps milliseconds
        reportJobRepository.save(job);
    }
}
