package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.response.ReportJobResponse;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.ReportJobMapper;
import com.salik.expensemanagement.model.ReportJob;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ReportJobRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ReportJobService: the repository and the worker are mocks, the mapper is the real one.
 * The mock worker does nothing, which is exactly what the real one looks like from here: it returns at once.
 */
@ExtendWith(MockitoExtension.class)
class ReportJobServiceTest {

    private static final CustomUserDetails SARA = new CustomUserDetails(new User("sara-id", "Sara Manager",
            "manager@example.com", "$2a$10$hash", Role.MANAGER, true, Instant.parse("2026-12-01T00:00:00Z")));

    @Mock
    private ReportJobRepository reportJobRepository;

    @Mock
    private ReportWorker reportWorker;

    private ReportJobService reportJobService;

    @BeforeEach
    void setUp() {
        reportJobService = new ReportJobService(reportJobRepository, reportWorker, new ReportJobMapper());
    }

    @Test
    void startMonthlyJob_savesAPendingJobHandsItToTheWorkerAndReturnsItAtOnce() {
        when(reportJobRepository.save(any(ReportJob.class))).thenAnswer(invocation -> {
            ReportJob job = invocation.getArgument(0);
            job.setId("job-1"); // MongoDB generates the id on save
            return job;
        });

        ReportJobResponse response = reportJobService.startMonthlyJob(2026, 12, SARA);

        assertThat(response.id()).isEqualTo("job-1");
        assertThat(response.year()).isEqualTo(2026);
        assertThat(response.month()).isEqualTo(12);
        assertThat(response.status()).isEqualTo(ReportStatus.PENDING);
        assertThat(response.requestedBy()).isEqualTo("sara-id");
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.result()).isNull();
        assertThat(response.completedAt()).isNull();
        verify(reportWorker).generateMonthly("job-1");
    }

    @Test
    void startMonthlyJob_queueFull_savesTheJobAsFailedAndRethrows() {
        when(reportJobRepository.save(any(ReportJob.class))).thenAnswer(invocation -> {
            ReportJob job = invocation.getArgument(0);
            job.setId("job-1");
            return job;
        });
        doThrow(new TaskRejectedException("queue full")).when(reportWorker).generateMonthly("job-1");

        assertThatThrownBy(() -> reportJobService.startMonthlyJob(2026, 12, SARA))
                .isInstanceOf(TaskRejectedException.class);

        // Saved twice: first as PENDING, then again as FAILED, so it is never left stuck at PENDING
        ArgumentCaptor<ReportJob> saved = ArgumentCaptor.forClass(ReportJob.class);
        verify(reportJobRepository, times(2)).save(saved.capture());
        ReportJob job = saved.getValue();
        assertThat(job.getStatus()).isEqualTo(ReportStatus.FAILED);
        assertThat(job.getErrorMessage()).isEqualTo("Too many reports are being generated. Try again later");
        assertThat(job.getCompletedAt()).isNotNull();
    }

    @Test
    void getJob_existingJob_returnsItsStatus() {
        ReportJob job = new ReportJob();
        job.setId("job-1");
        job.setStatus(ReportStatus.RUNNING);
        when(reportJobRepository.findById("job-1")).thenReturn(Optional.of(job));

        assertThat(reportJobService.getJob("job-1").status()).isEqualTo(ReportStatus.RUNNING);
    }

    @Test
    void getJob_unknownId_throwsNotFound() {
        when(reportJobRepository.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportJobService.getJob("nope"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Report job not found with id nope");
    }
}
