package com.salik.expensemanagement.service;

import com.salik.expensemanagement.config.AsyncConfig;
import com.salik.expensemanagement.dto.response.MonthlySummaryResponse;
import com.salik.expensemanagement.model.ReportJob;
import com.salik.expensemanagement.model.ReportStatus;
import com.salik.expensemanagement.repository.ReportJobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Proves the background part for real: a tiny Spring context with only AsyncConfig (the report- pool)
 * and ReportWorker, so the @Async proxy is in place. The database and ReportService are mocks.
 *
 * The trick: the mock ReportService waits for a "go" signal (a latch). If generateMonthly returns
 * while the report is still waiting, it did not run on our thread.
 */
@SpringJUnitConfig({AsyncConfig.class, ReportWorker.class})
class ReportWorkerAsyncTest {

    @Autowired
    private ReportWorker reportWorker; // the proxy, as any other bean would get it

    @MockitoBean
    private ReportJobRepository reportJobRepository;

    @MockitoBean
    private ReportService reportService;

    @Test
    void generateMonthly_returnsAtOnceAndRunsOnAReportThread() throws Exception {
        ReportJob job = new ReportJob();
        job.setId("job-1");
        job.setYear(2026);
        job.setMonth(12);
        job.setStatus(ReportStatus.PENDING);
        when(reportJobRepository.findById("job-1")).thenReturn(Optional.of(job));
        when(reportJobRepository.save(any(ReportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CountDownLatch go = new CountDownLatch(1);
        AtomicReference<String> reportThread = new AtomicReference<>();
        when(reportService.getMonthlySummary(2026, 12)).thenAnswer(invocation -> {
            reportThread.set(Thread.currentThread().getName());
            go.await(5, TimeUnit.SECONDS); // the report "takes" until the test says go
            return new MonthlySummaryResponse(2026, 12, 0, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, Map.of());
        });

        reportWorker.generateMonthly("job-1");

        // We are back while the report is still waiting for "go": the call did not wait for it
        assertThat(job.getStatus()).isNotEqualTo(ReportStatus.COMPLETED);

        go.countDown();
        verify(reportJobRepository, timeout(2000).times(2)).save(job); // RUNNING, then COMPLETED
        assertThat(job.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(reportThread.get()).startsWith("report-");
    }
}
