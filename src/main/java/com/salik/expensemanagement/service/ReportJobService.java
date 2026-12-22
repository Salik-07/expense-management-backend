package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.ReportJobResponse;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.ReportJobMapper;
import com.salik.expensemanagement.model.ReportJob;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.repository.ReportJobRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Starts background report jobs and looks them up.
 *
 * Who calls whom (always one way): ReportJobService → ReportWorker → ReportService.
 * Starting a job lives here, not in ReportService, because the worker already uses ReportService:
 * if the two needed each other, Spring would refuse to start.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportJobService {

    private final ReportJobRepository reportJobRepository;
    private final ReportWorker reportWorker;
    private final ReportJobMapper reportJobMapper;

    /**
     * Saves a PENDING job, hands it to a report- thread, and returns at once, without waiting for the report.
     *
     * The returned job is still PENDING: the client polls GET /api/reports/jobs/{id} for the result.
     *
     * If the thread pool is full (4 threads busy, 50 waiting), the pool refuses the job with
     * TaskRejectedException. The job is then saved as FAILED, so it is never left stuck at PENDING,
     * and the exception goes on to GlobalExceptionHandler, which answers 503.
     */
    public ReportJobResponse startMonthlyJob(int year, int month, CustomUserDetails user) {
        ReportJob job = new ReportJob();
        job.setYear(year);
        job.setMonth(month);
        job.setStatus(ReportStatus.PENDING);
        job.setRequestedBy(user.getId());
        job.setCreatedAt(now());
        job = reportJobRepository.save(job); // now it has an id

        log.info("Report job created. jobId={}, year={}, month={}, requestedBy={}",
                job.getId(), year, month, user.getId());
        try {
            reportWorker.generateMonthly(job.getId()); // goes through the @Async proxy: returns at once
        } catch (TaskRejectedException ex) {
            job.setStatus(ReportStatus.FAILED);
            job.setErrorMessage("Too many reports are being generated. Try again later");
            job.setCompletedAt(now());
            reportJobRepository.save(job);
            log.warn("Report job rejected: the report queue is full. jobId={}", job.getId());
            throw ex;
        }
        return reportJobMapper.toResponse(job);
    }

    /** One job with its current status, and the result once COMPLETED. Unknown id → 404. */
    public ReportJobResponse getJob(String jobId) {
        return reportJobRepository.findById(jobId)
                .map(reportJobMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Report job", jobId));
    }

    /** MongoDB keeps milliseconds, so the response shows the same time that is stored. */
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }
}
