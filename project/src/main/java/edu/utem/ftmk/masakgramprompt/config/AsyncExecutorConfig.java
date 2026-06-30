package edu.utem.ftmk.masakgramprompt.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * AsyncExecutorConfig
 *
 * Provides a bounded, named executor for the @Async experiment pipeline
 * (PipelineService.runQueuedExperimentAsync / rerunExperimentAsync).
 *
 * Without this bean, Spring's @EnableAsync falls back to
 * SimpleAsyncTaskExecutor, which spawns a brand-new, unbounded OS thread
 * for every queued experiment — e.g. queuing 160 transcript×technique
 * combos in one /experiments/run call creates 160 live threads
 * simultaneously, all blocked waiting on Ollama's single CPU inference
 * slot. That's pure overhead (thread stack memory, OS context switching,
 * Hikari connection-pool contention) with zero actual parallel benefit,
 * since Ollama on CPU only processes one request at a time per model.
 *
 * experimentExecutor instead runs at most `experiment.batch.concurrency`
 * experiments at a time (default 1, matching CPU-bound Ollama reality)
 * and queues the rest in an unbounded LinkedBlockingQueue (the executor's
 * default) rather than spawning threads for them — so BATCH PROGRESS
 * logging and the "running" count actually mean "doing work right now",
 * not "waiting in line somewhere".
 *
 * Tune experiment.batch.concurrency in application.properties if you
 * ever run multiple Ollama instances / move to GPU and can genuinely
 * handle more than 1 inference in flight at once.
 */
@Configuration
public class AsyncExecutorConfig {

    @Value("${experiment.batch.concurrency:1}")
    private int concurrency;

    @Bean(name = "experimentExecutor")
    public ThreadPoolTaskExecutor experimentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setThreadNamePrefix("experiment-");
        // Caller (the controller thread queuing the batch) just blocks
        // briefly submitting tasks rather than ever rejecting — queue
        // capacity is effectively unbounded for our batch sizes.
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}