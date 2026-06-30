package edu.utem.ftmk.masakgramprompt.pipeline.env;

import edu.utem.ftmk.masakgramprompt.pipeline.exception.TranscriberException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * EnvironmentResolver
 *
 * Resolves absolute paths to external tools (Python, yt-dlp) on the host machine.
 * Scans common install locations so the pipeline works across Windows, macOS,
 * and Linux without manual configuration when pythonExecutable is left blank.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.env
 * Based on Week 4 EnvironmentResolver — package renamed only.
 */
public class EnvironmentResolver {

    private static final Logger log = LoggerFactory.getLogger(EnvironmentResolver.class);

    // Common Python executable names in PATH order
    private static final List<String> PYTHON_CANDIDATES = Arrays.asList(
        "python", "python3", "python3.11", "python3.10", "python3.9"
    );

    // Common Python install locations (Windows Anaconda, macOS Homebrew/Anaconda, Linux)
    private static final List<String> PYTHON_PATHS = Arrays.asList(
        // Windows — Anaconda
        System.getProperty("user.home") + "/anaconda3/python.exe",
        System.getProperty("user.home") + "/Anaconda3/python.exe",
        "C:/ProgramData/anaconda3/python.exe",
        "C:/ProgramData/Anaconda3/python.exe",
        System.getProperty("user.home") + "/AppData/Local/Programs/Python/Python311/python.exe",
        System.getProperty("user.home") + "/AppData/Local/Programs/Python/Python310/python.exe",
        // macOS — Anaconda / Homebrew
        System.getProperty("user.home") + "/anaconda3/bin/python",
        System.getProperty("user.home") + "/opt/anaconda3/bin/python",
        "/usr/local/bin/python3",
        "/opt/homebrew/bin/python3",
        // Linux
        "/usr/bin/python3",
        "/usr/local/bin/python3"
    );

    // yt-dlp locations
    private static final List<String> YTDLP_PATHS = Arrays.asList(
        "yt-dlp",         // PATH
        "yt-dlp.exe",
        System.getProperty("user.home") + "/anaconda3/bin/yt-dlp",
        System.getProperty("user.home") + "/anaconda3/Scripts/yt-dlp.exe",
        "/usr/local/bin/yt-dlp",
        "/opt/homebrew/bin/yt-dlp"
    );

    /**
     * Resolves a working Python executable.
     * Checks common install paths; falls back to PATH candidates.
     *
     * @return absolute or PATH-relative Python executable string
     * @throws TranscriberException if no Python executable can be found
     */
    public String resolvePython() throws TranscriberException {
        for (String path : PYTHON_PATHS) {
            if (new File(path).exists()) {
                log.debug("Found Python at: {}", path);
                return path;
            }
        }
        // Fall back to PATH
        for (String candidate : PYTHON_CANDIDATES) {
            if (isOnPath(candidate)) {
                log.debug("Found Python on PATH: {}", candidate);
                return candidate;
            }
        }
        throw new TranscriberException(
            "Could not find a Python executable. " +
            "Install Python/Anaconda and set transcriber.python-executable in application.properties.");
    }

    /**
     * Resolves the yt-dlp executable.
     *
     * @return yt-dlp path
     * @throws TranscriberException if yt-dlp is not found
     */
    public String resolveYtDlp() throws TranscriberException {
        for (String path : YTDLP_PATHS) {
            if (new File(path).exists() || isOnPath(path)) {
                log.debug("Found yt-dlp at: {}", path);
                return path;
            }
        }
        throw new TranscriberException(
            "Could not find yt-dlp. Install it with: pip install yt-dlp");
    }

    /** Cheap check: see if a command name is callable on PATH by testing if the file exists. */
    private boolean isOnPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return false;
        String sep = File.pathSeparator;
        for (String dir : pathEnv.split(sep)) {
            File f = new File(dir, command);
            if (f.exists() && f.canExecute()) return true;
            // Windows: also check .exe
            File fExe = new File(dir, command + ".exe");
            if (fExe.exists() && fExe.canExecute()) return true;
        }
        return false;
    }
}
