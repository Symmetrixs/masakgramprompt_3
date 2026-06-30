package edu.utem.ftmk.masakgramprompt.service;

import edu.utem.ftmk.masakgramprompt.pipeline.AudioStreamTranscriber;
import edu.utem.ftmk.masakgramprompt.pipeline.InstagramStreamExtractor;
import edu.utem.ftmk.masakgramprompt.pipeline.config.TranscriberConfig;
import edu.utem.ftmk.masakgramprompt.pipeline.env.EnvironmentResolver;
import edu.utem.ftmk.masakgramprompt.pipeline.exception.TranscriberException;
import edu.utem.ftmk.masakgramprompt.pipeline.process.ProcessRunner;
import edu.utem.ftmk.masakgramprompt.pipeline.util.TranscriptionResult;
import edu.utem.ftmk.masakgramprompt.repository.ReelRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * TranscriptionService
 *
 * Glues the Week 4 pipeline classes into the Spring Boot application.
 * Called by ReelController when the user triggers transcription for a reel.
 *
 * Flow:
 *   1. Extract direct stream URL from Instagram (yt-dlp)
 *   2. Download audio and transcribe (yt-dlp + faster-whisper)
 *   3. Write transcript .txt file to disk
 *   4. Insert audio_file record into MySQL
 *   5. Insert transcript record into MySQL
 *
 * @Async means this runs on a background thread so the HTTP response
 * returns a 202 immediately and the UI polls for completion.
 *
 * Package : edu.utem.ftmk.masakgramprompt.service
 */
@Service
public class TranscriptionService {

    private static final Logger log = LoggerFactory.getLogger(TranscriptionService.class);

    private final TranscriberConfig config;
    private final ReelRepository    reelRepo;

    /** Tracks reel IDs currently being transcribed to prevent duplicate runs. */
    private final Set<Integer> inProgress = Collections.synchronizedSet(new HashSet<>());

    public TranscriptionService(TranscriberConfig config, ReelRepository reelRepo) {
        this.config   = config;
        this.reelRepo = reelRepo;
    }

    /** Returns true if this reel is currently being processed. */
    public boolean isInProgress(int reelId) {
        return inProgress.contains(reelId);
    }

    /**
     * Runs the full download + transcription pipeline for one reel asynchronously.
     * Saves audio + transcript files to disk and inserts records into MySQL.
     *
     * @param reelId   reel_id in the database
     * @param reelUrl  full Instagram reel URL
     * @param memberName name of the team member who identified this reel (for filename)
     */
    @Async
    public void transcribeReel(int reelId, String reelUrl, String memberName) {

        // Atomic guard: only one thread may add this reelId to inProgress.
        // synchronized on the set so two concurrent async tasks can't both
        // pass the check before either has finished adding.
        synchronized (inProgress) {
            if (inProgress.contains(reelId)) {
                log.warn("Skipping duplicate transcription — reel {} is already in progress", reelId);
                return;
            }
            inProgress.add(reelId);
        }

        // DB-level guard: catches the case where the app restarted mid-run
        // (inProgress was cleared) but the transcript was already written.
        if (reelRepo.hasTranscript(reelId)) {
            inProgress.remove(reelId);
            log.warn("Skipping transcription — transcript already exists for reel {}", reelId);
            return;
        }

        log.info("=== Transcription started for reel {} ===", reelId);
        log.info("URL: {}", reelUrl);

        ProcessRunner       runner      = new ProcessRunner();
        EnvironmentResolver envResolver = new EnvironmentResolver();

        try {
            // ── Step 1: Extract stream URL ────────────────────────────────────
            log.info("Step 1: Extracting stream URL ...");
            InstagramStreamExtractor extractor =
                new InstagramStreamExtractor(runner, envResolver, config);
            String streamUrl = extractor.extract(reelUrl);
            log.info("Stream URL extracted.");

            // ── Step 2: Download audio + transcribe ───────────────────────────
            log.info("Step 2: Downloading audio and transcribing ...");
            AudioStreamTranscriber transcriber =
                new AudioStreamTranscriber(runner, envResolver, config);
            TranscriptionResult result = transcriber.transcribe(reelUrl, streamUrl);
            log.info("Transcription status: {}", result.getStatus());

            // ── Step 3: Write .txt file ───────────────────────────────────────
            log.info("Step 3: Writing transcript file ...");
            String reelIdInstagram = extractReelIdFromUrl(reelUrl);
            String safeNamePart    = sanitizeName(memberName);
            String timestamp       = LocalDateTime.now()
                                       .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
            String fileName        = reelIdInstagram + "_" + safeNamePart + ".txt";
            String transcriptDir   = resolveAbsoluteDir(config.getTranscriptOutputDir());
            String filePath        = transcriptDir + File.separator + fileName;

            writeTranscriptFile(filePath, reelUrl, result, timestamp);
            long fileSize = new File(filePath).length();
            log.info("Transcript written: {} ({} bytes)", filePath, fileSize);

            // ── Step 4: Derive audio file path and find the actual file ───────
            String audioDir  = resolveAbsoluteDir(config.getAudioOutputDir());
            String audioPath = audioDir + File.separator + reelIdInstagram + ".mp3";
            File   audioFile = new File(audioPath);
            long   audioSize = audioFile.exists() ? audioFile.length() : 0L;
            String audioName = reelIdInstagram + ".mp3";

            // ── Step 5: Insert audio_file record ──────────────────────────────
            log.info("Step 4: Saving audio_file record to DB ...");
            // Guard: skip insert if a row already exists (e.g. crash-restart mid-run)
            int audioId;
            if (reelRepo.hasAudio(reelId)) {
                audioId = reelRepo.getAudioId(reelId);
                log.warn("audio_file already exists for reel {} — reusing id={}", reelId, audioId);
            } else {
                audioId = reelRepo.insertAudioFile(reelId, audioName, audioPath, audioSize);
                log.info("audio_file inserted: id={}", audioId);
            }

            // ── Step 6: Insert transcript record ─────────────────────────────
            log.info("Step 5: Saving transcript record to DB ...");
            // Guard: skip insert if transcript already exists
            int transcriptId;
            if (reelRepo.hasTranscript(reelId)) {
                transcriptId = reelRepo.getTranscriptId(reelId);
                log.warn("transcript already exists for reel {} — reusing id={}", reelId, transcriptId);
            } else {
                transcriptId = reelRepo.insertTranscript(
                    reelId, audioId, fileName, filePath, fileSize);
                log.info("transcript inserted: id={}", transcriptId);
            }

            log.info("=== Transcription complete for reel {} (transcriptId={}) ===",
                     reelId, transcriptId);

        } catch (TranscriberException e) {
            log.error("Transcription pipeline failed for reel {}: {}", reelId, e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error during transcription for reel {}: {}",
                      reelId, e.getMessage(), e);
        } finally {
            inProgress.remove(reelId);
        }
    }

    /**
     * Returns the current processing status for a reel based on DB records.
     * Used by the polling endpoint in ReelController.
     */
    public Map<String, Object> getReelStatus(int reelId) {
        boolean hasAudio      = reelRepo.hasAudio(reelId);
        boolean hasTranscript = reelRepo.hasTranscript(reelId);

        String status;
        if (hasTranscript) status = "transcribed";
        else if (hasAudio) status = "audio_ready";
        else               status = "pending";

        Map<String, Object> statusMap = new java.util.LinkedHashMap<>();
        statusMap.put("reelId",        reelId);
        statusMap.put("hasAudio",      hasAudio);
        statusMap.put("hasTranscript", hasTranscript);
        statusMap.put("status",        status);
        return statusMap;
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Writes the transcript text to a .txt file in the standard format
     * used by the existing 40 transcripts (with the === header block).
     */
    private void writeTranscriptFile(String filePath, String reelUrl,
                                     TranscriptionResult result,
                                     String timestamp) throws IOException {
        Files.createDirectories(Paths.get(filePath).getParent());
        try (FileWriter fw = new FileWriter(filePath)) {
            fw.write("=== Instagram Audio Transcription ===\n");
            fw.write("Source URL   : " + reelUrl + "\n");
            fw.write("Completed At : " + timestamp + "\n");
            fw.write("Model        : " + result.getWhisperModel() + "\n");
            fw.write("Language     : " + result.getLanguage() + "\n");
            fw.write("Status       : " + result.getStatus() + "\n");
            fw.write("=====================================\n\n");
            fw.write(result.getTranscribedText());
        }
    }

    private String extractReelIdFromUrl(String url) {
        java.util.regex.Matcher m =
            java.util.regex.Pattern.compile("/(?:reel|p)/([A-Za-z0-9_-]+)").matcher(url);
        if (m.find()) return m.group(1);
        return url.replaceAll("https?://", "")
                  .replaceAll("[^A-Za-z0-9_-]", "_")
                  .replaceAll("_+", "_")
                  .replaceAll("^_|_$", "");
    }

    private String sanitizeName(String name) {
        if (name == null || name.isBlank()) return "unknown";
        return name.trim().toUpperCase()
                   .replaceAll("[^A-Z0-9]", "_")
                   .replaceAll("_+", "_")
                   .replaceAll("^_|_$", "");
    }

    private String resolveAbsoluteDir(String configuredPath) {
        File f = new File(configuredPath);
        if (f.isAbsolute()) return configuredPath;
        return System.getProperty("user.dir") + File.separator + configuredPath;
    }
}