package edu.utem.ftmk.masakgramprompt.pipeline.process;

/**
 * ProcessResult
 *
 * Holds the captured output of an external subprocess (yt-dlp, Python).
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.process
 * Based on Week 4 ProcessResult — package renamed only.
 */
public class ProcessResult {

    private final int    exitCode;
    private final String stdout;
    private final String stderr;

    public ProcessResult(int exitCode, String stdout, String stderr) {
        this.exitCode = exitCode;
        this.stdout   = stdout   != null ? stdout   : "";
        this.stderr   = stderr   != null ? stderr   : "";
    }

    public int    getExitCode() { return exitCode; }
    public String getStdout()   { return stdout; }
    public String getStderr()   { return stderr; }
    public boolean isSuccess()  { return exitCode == 0; }

    @Override
    public String toString() {
        return "ProcessResult{exitCode=" + exitCode +
               ", stdout.length=" + stdout.length() +
               ", stderr.length=" + stderr.length() + "}";
    }
}
