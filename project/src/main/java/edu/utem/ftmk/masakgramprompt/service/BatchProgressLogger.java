package edu.utem.ftmk.masakgramprompt.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Logs a one-line batch progress summary to the console every 15s, but
 * only while there's actually work in flight (pending or running > 0).
 * Stays silent the rest of the time so it doesn't spam the log when the
 * app is just idling with the dashboard open.
 *
 * Why this exists: the dashboard's own polling (GET /experiments/progress,
 * GET /stats) fires the same kind of JDBC queries every 5s regardless of
 * whether a batch is actually running, so the JDBC debug log alone can't
 * tell you if experiments are progressing or stuck. This logs at INFO
 * (visible even with JDBC debug logging off).
 *
 * Stall detection tracks time since the *last actual progress*
 * (experimentExecutor runs at concurrency=1, so a single slow CPU
 * inference can easily take longer than one 15s tick — that's normal,
 * not a stall, so we don't warn on every quiet tick). A WARN only fires
 * once no experiment has completed for `experiment.stall.threshold.seconds`
 * (default 180s) straight, which is long enough that even a slow model
 * should have finished at least one attempt by then. The very first tick
 * after startup just establishes the baseline silently — it used to warn
 * immediately every time regardless of whether anything was actually wrong.
 */
@Component
public class BatchProgressLogger {

    private static final Logger log = LoggerFactory.getLogger(BatchProgressLogger.class);

    private final JdbcTemplate jdbc;

    @Value("${experiment.stall.threshold.seconds:180}")
    private long stallThresholdSeconds;

    private int lastCompleted = -1;
    private Instant lastProgressTime = Instant.now();

    public BatchProgressLogger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelay = 15000, initialDelay = 15000)
    public void logProgress() {
        Map<String, Object> row = jdbc.queryForMap(
            "SELECT " +
            "COUNT(*) AS total, " +
            "SUM(CASE WHEN status='completed' THEN 1 ELSE 0 END) AS completed, " +
            "SUM(CASE WHEN status='running'   THEN 1 ELSE 0 END) AS running, " +
            "SUM(CASE WHEN status='pending'   THEN 1 ELSE 0 END) AS pending, " +
            "SUM(CASE WHEN status='failed'    THEN 1 ELSE 0 END) AS failed " +
            "FROM experiment");

        int total     = nz(row.get("total"));
        int completed = nz(row.get("completed"));
        int running   = nz(row.get("running"));
        int pending   = nz(row.get("pending"));
        int failed    = nz(row.get("failed"));

        Instant now = Instant.now();

        // Nothing in flight — stay quiet, just resync the baseline.
        if (running == 0 && pending == 0) {
            lastCompleted = completed;
            lastProgressTime = now;
            return;
        }

        // First tick ever (or first tick since the last idle period) —
        // establish the baseline silently. No prior data point exists to
        // compare against, so there's nothing to legitimately warn about.
        if (lastCompleted < 0) {
            lastCompleted = completed;
            lastProgressTime = now;
            log.info("BATCH PROGRESS: tracking started - {}/{} completed | {} running | {} pending | {} failed",
                completed, total, running, pending, failed);
            return;
        }

        if (completed > lastCompleted) {
            long secsSinceLastProgress = Duration.between(lastProgressTime, now).getSeconds();
            int delta = completed - lastCompleted;
            double perMin = secsSinceLastProgress > 0 ? delta * 60.0 / secsSinceLastProgress : 0;
            log.info("BATCH PROGRESS: {}/{} completed | {} running | {} pending | {} failed | +{} since last check (~{}/min)",
                completed, total, running, pending, failed, delta, String.format("%.1f", perMin));
            lastCompleted = completed;
            lastProgressTime = now;
            return;
        }

        // No new completions yet - only escalate to a WARN once it's been
        // quiet for longer than the stall threshold. Anything shorter than
        // that is normal: with concurrency=1, a single slow CPU inference
        // can easily take more than one 15s tick to finish.
        long secsSinceLastProgress = Duration.between(lastProgressTime, now).getSeconds();
        if (secsSinceLastProgress >= stallThresholdSeconds) {
            log.warn("BATCH PROGRESS: {}/{} completed | {} running | {} pending | {} failed | NO progress in {}s - possible stall",
                completed, total, running, pending, failed, secsSinceLastProgress);
        }
        // else: still within normal single-inference latency - say nothing.
    }

    private int nz(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }
}