package edu.utem.ftmk.masakgramprompt.controller;

import edu.utem.ftmk.masakgramprompt.model.Reel;
import edu.utem.ftmk.masakgramprompt.repository.ReelRepository;
import edu.utem.ftmk.masakgramprompt.service.TranscriptionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * ReelController
 *
 * REST endpoints for reel management and transcription triggering.
 *
 * GET  /api/reels                    — list all reels with status
 * GET  /api/reels/{id}/status        — poll single reel status
 * GET  /api/reels/batch/status       — poll all reels status at once
 * POST /api/reels/{id}/transcribe    — transcribe one reel
 * POST /api/reels/batch/transcribe   — transcribe multiple reels (concurrency limited)
 *
 * Package : edu.utem.ftmk.masakgramprompt.controller
 */
@RestController
@RequestMapping("/api/reels")
@CrossOrigin(origins = "*")
public class ReelController {

    private final ReelRepository       reelRepo;
    private final TranscriptionService transcriptionService;

    public ReelController(ReelRepository reelRepo,
                          TranscriptionService transcriptionService) {
        this.reelRepo            = reelRepo;
        this.transcriptionService = transcriptionService;
    }

    /** GET /api/reels — all reels with audio/transcript status */
    @GetMapping
    public List<Reel> getAllReels() {
        return reelRepo.findAllWithStatus();
    }

    /** GET /api/reels/{id} */
    @GetMapping("/{id}")
    public ResponseEntity<Reel> getOne(@PathVariable int id) {
        return reelRepo.findById(id)
                       .map(ResponseEntity::ok)
                       .orElse(ResponseEntity.notFound().build());
    }

    /** GET /api/reels/{id}/status — poll single reel */
    @GetMapping("/{id}/status")
    public ResponseEntity<Map<String, Object>> getStatus(@PathVariable int id) {
        return ResponseEntity.ok(transcriptionService.getReelStatus(id));
    }

    /**
     * GET /api/reels/batch/status
     * Returns status for all reels in one call — used by batch polling.
     * Response: { reelId -> { hasAudio, hasTranscript, status, inProgress } }
     */
    @GetMapping("/batch/status")
    public Map<Integer, Map<String, Object>> getBatchStatus() {
        Map<Integer, Map<String, Object>> result = new LinkedHashMap<>();
        List<Reel> reels = reelRepo.findAllWithStatus();
        for (Reel r : reels) {
            Map<String, Object> s = transcriptionService.getReelStatus(r.getReelId());
            s.put("inProgress", transcriptionService.isInProgress(r.getReelId()));
            result.put(r.getReelId(), s);
        }
        return result;
    }

    /**
     * POST /api/reels/{id}/transcribe
     * Transcribes one reel. Returns 409 if already done or in progress.
     */
    @PostMapping("/{id}/transcribe")
    public ResponseEntity<Map<String, Object>> transcribe(
            @PathVariable int id,
            @RequestBody(required = false) Map<String, String> body) {

        Optional<Reel> reelOpt = reelRepo.findById(id);
        if (reelOpt.isEmpty()) return ResponseEntity.notFound().build();

        Reel reel = reelOpt.get();

        if (reelRepo.hasTranscript(id)) {
            return ResponseEntity.status(409).body(Map.of(
                "status",  "already_transcribed",
                "message", "Transcript already exists for reel " + id));
        }

        if (transcriptionService.isInProgress(id)) {
            return ResponseEntity.status(409).body(Map.of(
                "status",  "in_progress",
                "message", "Reel " + id + " is already being transcribed"));
        }

        String reelUrl    = (body != null && body.containsKey("reelUrl"))
                            ? body.get("reelUrl") : reel.getReelUrl();
        String memberName = reel.getIdentifiedByName();

        transcriptionService.transcribeReel(id, reelUrl, memberName);

        return ResponseEntity.accepted().body(Map.of(
            "status",  "started",
            "reelId",  id,
            "message", "Transcription started for reel " + id));
    }

    /**
     * POST /api/reels/batch/transcribe
     * Queues multiple reels for transcription with a concurrency limit.
     * Skips reels that are already transcribed or currently in progress.
     *
     * Body: { "reelIds": [1,2,3,...], "concurrency": 3 }
     *   reelIds    — list of reel IDs to transcribe (omit = all pending reels)
     *   concurrency — max parallel transcriptions (default 2, max 5)
     *
     * Returns immediately with a summary of what was queued.
     */
    @PostMapping("/batch/transcribe")
    public ResponseEntity<Map<String, Object>> batchTranscribe(
            @RequestBody(required = false) Map<String, Object> body) {

        // Parse concurrency (default 2, cap at 5)
        int concurrency = 2;
        if (body != null && body.containsKey("concurrency")) {
            try { concurrency = Math.min(5, Math.max(1,
                Integer.parseInt(body.get("concurrency").toString()))); }
            catch (NumberFormatException ignored) {}
        }

        // Determine which reels to process
        List<Integer> requestedIds = new ArrayList<>();
        if (body != null && body.containsKey("reelIds")) {
            @SuppressWarnings("unchecked")
            List<Object> ids = (List<Object>) body.get("reelIds");
            for (Object o : ids) {
                try { requestedIds.add(Integer.parseInt(o.toString())); }
                catch (NumberFormatException ignored) {}
            }
        }

        // If no IDs specified, use all reels
        if (requestedIds.isEmpty()) {
            reelRepo.findAllWithStatus().forEach(r -> requestedIds.add(r.getReelId()));
        }

        // Queue eligible reels respecting concurrency limit
        List<Integer> queued   = new ArrayList<>();
        List<Integer> skipped  = new ArrayList<>();
        int           running  = 0;

        for (int reelId : requestedIds) {
            if (reelRepo.hasTranscript(reelId)) {
                skipped.add(reelId);
                continue;
            }
            if (transcriptionService.isInProgress(reelId)) {
                skipped.add(reelId);
                continue;
            }
            if (running >= concurrency) {
                // Queue remaining ones — they'll be picked up in next batch call
                // For now just report them as skipped (not queued yet)
                skipped.add(reelId);
                continue;
            }

            Optional<Reel> reelOpt = reelRepo.findById(reelId);
            if (reelOpt.isEmpty()) { skipped.add(reelId); continue; }

            Reel reel = reelOpt.get();
            transcriptionService.transcribeReel(reelId, reel.getReelUrl(), reel.getIdentifiedByName());
            queued.add(reelId);
            running++;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("queued",      queued);
        response.put("queuedCount", queued.size());
        response.put("skipped",     skipped);
        response.put("skippedCount",skipped.size());
        response.put("concurrency", concurrency);
        response.put("message",     queued.isEmpty()
            ? "No reels to transcribe — all are done or in progress."
            : queued.size() + " reel(s) started (concurrency=" + concurrency + "). Call again for the next batch.");

        return ResponseEntity.accepted().body(response);
    }
}
