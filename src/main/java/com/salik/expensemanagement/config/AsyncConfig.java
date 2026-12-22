package com.salik.expensemanagement.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Background work for reports.
 *
 * The @EnableAsync annotation turns on Spring's @Async: a method marked @Async("reportExecutor") does not run on the
 * request's thread. Spring hands it to the thread pool below and the caller carries on at once.
 * That is how POST /api/reports/expenses/monthly/generate can answer 202 straight away.
 *
 * The pool, like a small team of workers with a waiting list:
 *   - 2 threads are always ready (core pool size)
 *   - when both are busy, new reports wait in a queue of up to 50
 *   - only when that queue is full does the pool grow, up to 4 threads (max pool size)
 *   - if 4 threads are busy and 50 are waiting, a new report is refused (TaskRejectedException)
 *
 * Thread names start with "report-", so the log shows which lines came from the background:
 *   [report-1] Report generation started. jobId=...
 *
 * On shutdown, reports that are already running get up to 30 seconds to finish (explained in reportExecutor).
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    /** The name used by @Async("reportExecutor"). */
    public static final String REPORT_EXECUTOR = "reportExecutor";

    @Bean(name = REPORT_EXECUTOR)
    public Executor reportExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("report-");

        // What happens to running reports when the app is stopped ("shutdown"),
        // e.g. Ctrl+C in the terminal, or a restart to deploy a new version.
        //
        // Without these two lines:
        //   Sara asks for a report at 10:00:00 and report-1 starts working on it. At 10:00:01 the app is stopped.
        //   - The thread is killed halfway through.
        //   - The job stays RUNNING in the database forever: no result, no error.
        //   - Sara keeps seeing "RUNNING" with no end.
        //
        // With them, at 10:00:01 the app is stopped:
        //   1. The pool stops taking new reports.
        //   2. The app waits until report-1 finishes (say 10:00:02); the job is saved as COMPLETED.
        //   3. Then the app shuts down.
        //
        // Why the 30-second limit: a stuck report must not keep the app from stopping forever.
        // After 30 seconds the app stops anyway.
        executor.setWaitForTasksToCompleteOnShutdown(true); // don't kill running reports; let them finish
        executor.setAwaitTerminationSeconds(30);            // but wait at most 30 seconds
        return executor;
    }
}
