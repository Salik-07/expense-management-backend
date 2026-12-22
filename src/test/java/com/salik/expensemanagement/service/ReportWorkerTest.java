package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.ReportJob;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.repository.ReportJobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ReportWorker's steps. Called directly here, without Spring, so there is no @Async
 * proxy and the method runs on the test's own thread: easy to check step by step.
 * ReportWorkerAsyncTest checks the background thread part.
 */
@ExtendWith(MockitoExtension.class)
class ReportWorkerTest {

    @Mock
    private ReportJobRepository reportJobRepository;

    @Mock
    private ReportService reportService;

    private ReportWorker reportWorker;

    /** The status of the job at each save, in order, e.g. [RUNNING, COMPLETED]. */
    private final List<ReportStatus> savedStatuses = new ArrayList<>();

    @BeforeEach
    void setUp() {
        reportWorker = new ReportWorker(reportJobRepository, reportService);
    }

    @Test
    void generateMonthly_success_savesRunningThenCompletedWithTheResult() {
        ReportJob job = pendingJob();
        givenStoredJob(job);
        MonthlySummaryResponse summary = new MonthlySummaryResponse(2026, 12, 1, new BigDecimal("2500.00"),
                new BigDecimal("2500.00"), new BigDecimal("0.00"), new BigDecimal("0.00"), Map.of());
        when(reportService.getMonthlySummary(2026, 12)).thenReturn(summary);

        reportWorker.generateMonthly("job-1");

        assertThat(savedStatuses).containsExactly(ReportStatus.RUNNING, ReportStatus.COMPLETED);
        assertThat(job.getResult()).isEqualTo(summary);
        assertThat(job.getErrorMessage()).isNull();
        assertThat(job.getCompletedAt()).isNotNull();
    }

    @Test
    void generateMonthly_reportFails_savesFailedWithAShortMessageAndThrowsNothing() {
        ReportJob job = pendingJob();
        givenStoredJob(job);
        when(reportService.getMonthlySummary(2026, 12)).thenThrow(new RuntimeException("database down"));

        reportWorker.generateMonthly("job-1"); // no exception reaches the caller

        assertThat(savedStatuses).containsExactly(ReportStatus.RUNNING, ReportStatus.FAILED);
        // The client only sees a short message; "database down" stays in the log
        assertThat(job.getErrorMessage()).isEqualTo("Report generation failed");
        assertThat(job.getResult()).isNull();
        assertThat(job.getCompletedAt()).isNotNull();
    }

    @Test
    void generateMonthly_unknownJob_doesNothing() {
        when(reportJobRepository.findById("nope")).thenReturn(Optional.empty());

        reportWorker.generateMonthly("nope");

        verify(reportJobRepository, never()).save(any());
        verify(reportService, never()).getMonthlySummary(anyInt(), anyInt());
    }

    private void givenStoredJob(ReportJob job) {
        when(reportJobRepository.findById("job-1")).thenReturn(Optional.of(job));
        when(reportJobRepository.save(any(ReportJob.class))).thenAnswer(invocation -> {
            ReportJob saved = invocation.getArgument(0);
            savedStatuses.add(saved.getStatus());
            return saved;
        });
    }

    private static ReportJob pendingJob() {
        ReportJob job = new ReportJob();
        job.setId("job-1");
        job.setYear(2026);
        job.setMonth(12);
        job.setStatus(ReportStatus.PENDING);
        job.setRequestedBy("sara-id");
        return job;
    }
}
