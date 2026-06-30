package edu.utem.ftmk.masakgramprompt.pipeline.process;

import edu.utem.ftmk.masakgramprompt.pipeline.exception.TranscriberException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * ProcessRunner
 *
 * Shared subprocess executor used by InstagramStreamExtractor
 * and AudioStreamTranscriber to run yt-dlp and Python.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.process
 * Based on Week 4 ProcessRunner — package renamed only.
 */
public class ProcessRunner {

    private static final Logger log = LoggerFactory.getLogger(ProcessRunner.class);

    /**
     * Runs an external command, captures stdout and stderr, and
     * waits up to timeoutSeconds for it to complete.
     *
     * @param timeoutSeconds maximum seconds to wait
     * @param command        command and arguments
     * @return ProcessResult with exit code, stdout, and stderr
     * @throws TranscriberException if the process cannot be started or times out
     */
    public ProcessResult run(int timeoutSeconds, List<String> command)
            throws TranscriberException {

        log.debug("Running command: {}", command);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(false);

        Process process;
        try {
            process = pb.start();
        } catch (IOException e) {
            throw new TranscriberException(
                "Failed to start process: " + command.get(0) + " — " + e.getMessage(), e);
        }

        // Read stdout and stderr concurrently to prevent blocking
        StringBuilder stdoutSb = new StringBuilder();
        StringBuilder stderrSb = new StringBuilder();

        Thread stdoutThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stdoutSb.append(line).append("\n");
                }
            } catch (IOException ignored) {}
        });

        Thread stderrThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    stderrSb.append(line).append("\n");
                    log.debug("stderr: {}", line);
                }
            } catch (IOException ignored) {}
        });

        stdoutThread.start();
        stderrThread.start();

        boolean finished;
        try {
            finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new TranscriberException("Process interrupted: " + command.get(0));
        }

        if (!finished) {
            process.destroyForcibly();
            throw new TranscriberException(
                "Process timed out after " + timeoutSeconds + "s: " + command.get(0));
        }

        try { stdoutThread.join(5000); } catch (InterruptedException ignored) {}
        try { stderrThread.join(5000); } catch (InterruptedException ignored) {}

        int exitCode = process.exitValue();
        ProcessResult result = new ProcessResult(exitCode, stdoutSb.toString(), stderrSb.toString());
        log.debug("Process finished: {}", result);
        return result;
    }
}
