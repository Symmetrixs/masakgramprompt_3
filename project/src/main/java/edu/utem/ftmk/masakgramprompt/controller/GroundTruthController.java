package edu.utem.ftmk.masakgramprompt.controller;

import edu.utem.ftmk.masakgramprompt.repository.GroundTruthRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * GroundTruthController
 *
 * REST endpoints for reading ground truth annotations.
 * Used by the fact-sheet UI to show reference ingredients alongside LLM output.
 *
 * Package : edu.utem.ftmk.masakgramprompt.controller
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class GroundTruthController {

    private final GroundTruthRepository groundTruthRepo;

    public GroundTruthController(GroundTruthRepository groundTruthRepo) {
        this.groundTruthRepo = groundTruthRepo;
    }

    /**
     * GET /api/ground-truth/{transcriptId}
     * Returns all ground truth ingredients for a transcript.
     * Called by the fact-sheet page to show the reference annotation panel.
     */
    @GetMapping("/ground-truth/{transcriptId}")
    public ResponseEntity<List<Map<String, Object>>> getByTranscript(
            @PathVariable int transcriptId) {
        List<Map<String, Object>> data = groundTruthRepo.findByTranscriptId(transcriptId);
        return ResponseEntity.ok(data);
    }

    /**
     * GET /api/ground-truth/{transcriptId}/exists
     * Returns {"exists": true/false} — used by the Reels tab to show
     * whether ground truth has been annotated for each reel.
     */
    @GetMapping("/ground-truth/{transcriptId}/exists")
    public ResponseEntity<Map<String, Object>> exists(@PathVariable int transcriptId) {
        boolean exists = groundTruthRepo.hasGroundTruth(transcriptId);
        return ResponseEntity.ok(Map.of(
            "transcriptId", transcriptId,
            "exists",       exists
        ));
    }
}