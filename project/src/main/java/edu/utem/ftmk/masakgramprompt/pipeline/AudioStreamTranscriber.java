package edu.utem.ftmk.masakgramprompt.pipeline;

import edu.utem.ftmk.masakgramprompt.pipeline.config.TranscriberConfig;
import edu.utem.ftmk.masakgramprompt.pipeline.env.EnvironmentResolver;
import edu.utem.ftmk.masakgramprompt.pipeline.exception.TranscriberException;
import edu.utem.ftmk.masakgramprompt.pipeline.process.ProcessResult;
import edu.utem.ftmk.masakgramprompt.pipeline.process.ProcessRunner;
import edu.utem.ftmk.masakgramprompt.pipeline.util.TranscriptionResult;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AudioStreamTranscriber
 *
 * Orchestrates the full pipeline for transcribing audio from an Instagram reel:
 *   1. Validates faster-whisper is importable.
 *   2. Extracts reel ID from Instagram URL.
 *   3. Creates audio output directory if absent.
 *   4. Downloads reel audio as MP3 via yt-dlp.
 *   5. Transcribes the saved audio via faster-whisper.
 *   6. Returns a TranscriptionResult.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline
 * Based on Week 4 AudioStreamTranscriber — audioOutputDir now comes
 * from TranscriberConfig instead of a hardcoded constant.
 */
public class AudioStreamTranscriber {

    private static final Logger log = LoggerFactory.getLogger(AudioStreamTranscriber.class);

    private static final Pattern REEL_ID_PATTERN =
        Pattern.compile("/(?:reel|p)/([A-Za-z0-9_-]+)");

    private final ProcessRunner       runner;
    private final EnvironmentResolver envResolver;
    private final TranscriberConfig   config;

    public AudioStreamTranscriber(ProcessRunner runner,
                                   EnvironmentResolver envResolver,
                                   TranscriberConfig config) {
        this.runner      = runner;
        this.envResolver = envResolver;
        this.config      = config;
    }

    /**
     * Downloads and transcribes a reel. The MP3 is saved to the configured
     * audio output directory; the TranscriptionResult carries the text.
     *
     * @param instagramUrl full Instagram reel URL
     * @param streamUrl    CDN stream URL from InstagramStreamExtractor (metadata only)
     * @return TranscriptionResult with transcribed text
     * @throws TranscriberException if any pipeline step fails
     */
    public TranscriptionResult transcribe(String instagramUrl, String streamUrl)
            throws TranscriberException {

        validateInputs(instagramUrl, streamUrl);

        String pythonPath = resolvePython();
        String ytDlpPath  = envResolver.resolveYtDlp();

        log.info("Python : {}", pythonPath);
        log.info("yt-dlp : {}", ytDlpPath);
        log.info("Config : {}", config);

        validateFasterWhisperInstalled(pythonPath);

        String reelId     = extractReelId(instagramUrl);
        String outputDir  = resolveAbsoluteDir(config.getAudioOutputDir());
        String outputPath = outputDir + File.separator + reelId + ".mp3";

        ensureDirectory(outputDir);

        log.info("Reel ID    : {}", reelId);
        log.info("Audio path : {}", outputPath);

        downloadAudio(ytDlpPath, instagramUrl, outputPath);

        log.info("Starting transcription ...");
        ProcessResult result = runTranscription(pythonPath, outputPath);
        return buildResult(result, instagramUrl, streamUrl);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String resolvePython() throws TranscriberException {
        String configured = config.getPythonExecutable();
        if (configured != null && !configured.isBlank()) {
            log.debug("Using configured Python: {}", configured);
            return configured;
        }
        return envResolver.resolvePython();
    }

    private void validateInputs(String instagramUrl, String streamUrl)
            throws TranscriberException {
        if (StringUtils.isBlank(instagramUrl))
            throw new TranscriberException("Instagram URL must not be blank.");
        if (StringUtils.isBlank(streamUrl))
            throw new TranscriberException("Stream URL is blank — extraction may have failed.");
    }

    private String extractReelId(String instagramUrl) {
        Matcher m = REEL_ID_PATTERN.matcher(instagramUrl);
        if (m.find()) return m.group(1);
        log.warn("Could not extract reel ID from URL, using sanitised fallback: {}", instagramUrl);
        return instagramUrl
            .replaceAll("https?://", "")
            .replaceAll("[^A-Za-z0-9_-]", "_")
            .replaceAll("_+", "_")
            .replaceAll("^_|_$", "");
    }

    /**
     * Resolves a path that may be relative (e.g. "audio") to an absolute path
     * anchored at the JVM working directory (the Eclipse project root).
     */
    private String resolveAbsoluteDir(String configuredPath) {
        File f = new File(configuredPath);
        if (f.isAbsolute()) return configuredPath;
        return System.getProperty("user.dir") + File.separator + configuredPath;
    }

    private void ensureDirectory(String dir) throws TranscriberException {
        try {
            Files.createDirectories(Path.of(dir));
        } catch (IOException e) {
            throw new TranscriberException(
                "Failed to create output directory: " + dir + " — " + e.getMessage(), e);
        }
    }

    private void validateFasterWhisperInstalled(String pythonPath)
            throws TranscriberException {
        List<String> cmd = Arrays.asList(pythonPath, "-c", "import faster_whisper");
        ProcessResult r  = runner.run(30, cmd);
        if (!r.isSuccess()) {
            throw new TranscriberException(
                "faster-whisper not importable by: " + pythonPath +
                "\nInstall with: pip install faster-whisper" +
                (r.getStderr().isBlank() ? "" : "\nDetails: " + r.getStderr().trim()));
        }
    }

    private void downloadAudio(String ytDlpPath, String instagramUrl, String outputPath)
            throws TranscriberException {

        log.info("Downloading audio ...");
        String outputTemplate = outputPath.replace(".mp3", ".%(ext)s");

        List<String> command = Arrays.asList(
            ytDlpPath,
            "--extract-audio",
            "--audio-format", "mp3",
            "--output", outputTemplate,
            instagramUrl
        );

        ProcessResult result = runner.run(config.getYtDlpTimeoutSeconds(), command);

        if (!result.isSuccess()) {
            throw new TranscriberException(
                "yt-dlp audio download failed (exit " + result.getExitCode() + ")" +
                (result.getStderr().isBlank() ? "" : "\n" + result.getStderr().trim()));
        }

        File outputFile = new File(outputPath);
        if (!outputFile.exists()) {
            throw new TranscriberException(
                "yt-dlp completed but audio file not found at: " + outputPath);
        }

        log.info("Audio saved: {} ({} bytes)", outputPath, outputFile.length());
    }

    private ProcessResult runTranscription(String pythonPath, String audioFilePath)
            throws TranscriberException {
        String script = buildPythonScript(audioFilePath);
        log.debug("Whisper script:\n{}", script);

        // Write the script to a temp .py file instead of using -c.
        // On Windows, ProcessBuilder passes -c arguments through cmd.exe which
        // strips double-quotes, turning "medium" into medium and causing a
        // SyntaxError. Running a .py file bypasses that quoting issue entirely.
        java.io.File tempScript;
        try {
            tempScript = java.io.File.createTempFile("whisper_", ".py");
            tempScript.deleteOnExit();
            java.nio.file.Files.writeString(tempScript.toPath(), script,
                java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new TranscriberException(
                "Failed to write temporary whisper script: " + e.getMessage(), e);
        }

        List<String> command = Arrays.asList(pythonPath, tempScript.getAbsolutePath());
        ProcessResult result = runner.run(config.getWhisperTimeoutSeconds(), command);
        tempScript.delete();
        return result;
    }

    private String buildPythonScript(String audioFilePath) {
        // Escape backslashes and double-quotes so the path is safe inside a Python string
        String safePath  = audioFilePath.replace("\\", "\\\\").replace("\"", "\\\"");
        String lang      = config.getLanguage();
        String langParam = (lang == null || lang.isBlank()) ? "None" : "\"" + lang + "\"";

        return "from faster_whisper import WhisperModel; "
             + "model = WhisperModel("
             +     "\"" + config.getWhisperModel() + "\", "
             +     "device=\"" + config.getDevice() + "\", "
             +     "compute_type=\"" + config.getComputeType() + "\""
             + "); "
             + "segments, info = model.transcribe("
             +     "\"" + safePath + "\", "
             +     "language=" + langParam + ", "
             +     "beam_size=5"
             + "); "
             + "print(f\"Detected language: {info.language} "
             +       "(probability: {info.language_probability:.2f})\"); "
             + "[print(segment.text.strip()) for segment in segments]";
    }

    private TranscriptionResult buildResult(ProcessResult result,
                                            String instagramUrl,
                                            String streamUrl)
            throws TranscriberException {

        if (!result.isSuccess()) {
            throw new TranscriberException(
                "faster-whisper exited with code " + result.getExitCode() +
                buildWhisperErrorHint(result.getStderr()));
        }

        String raw      = result.getStdout().trim();
        String text     = extractTranscribedText(raw);
        String langInfo = extractDetectedLanguage(raw);

        log.info("Language info  : {}", langInfo);
        log.info("Transcript len : {} chars", text.length());

        if (StringUtils.isBlank(text)) {
            log.warn("Transcription produced no text — audio may be silent.");
        }

        return new TranscriptionResult(text, instagramUrl, streamUrl,
                config.getWhisperModel(), config.getLanguage());
    }

    private String extractTranscribedText(String raw) {
        if (StringUtils.isBlank(raw)) return "";
        StringBuilder sb = new StringBuilder();
        for (String line : raw.split("\\r?\\n")) {
            if (line.startsWith("Detected language:")) continue;
            if (!line.isBlank()) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(line.trim());
            }
        }
        return sb.toString();
    }

    private String extractDetectedLanguage(String raw) {
        if (StringUtils.isBlank(raw)) return "unknown";
        for (String line : raw.split("\\r?\\n")) {
            if (line.startsWith("Detected language:")) return line.trim();
        }
        return "unknown";
    }

    private String buildWhisperErrorHint(String stderr) {
        if (StringUtils.isBlank(stderr)) return "";
        String lower = stderr.toLowerCase();
        if (lower.contains("no module named"))  return "\nfaster-whisper not found. Run: pip install faster-whisper";
        if (lower.contains("ffmpeg"))           return "\nffmpeg error. Ensure ffmpeg is installed.";
        if (lower.contains("out of memory"))    return "\nOut of memory. Use a smaller whisper model.";
        if (lower.contains("no such file"))     return "\nAudio file not found. yt-dlp download may have failed.";
        return "\nfaster-whisper stderr: " + stderr.trim();
    }
}