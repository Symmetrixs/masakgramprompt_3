package edu.utem.ftmk.masakgramprompt.controller;

import edu.utem.ftmk.masakgramprompt.model.Experiment;
import edu.utem.ftmk.masakgramprompt.model.ExperimentRequest;
import edu.utem.ftmk.masakgramprompt.repository.ExperimentRepository;
import edu.utem.ftmk.masakgramprompt.repository.TranscriptRepository;
import edu.utem.ftmk.masakgramprompt.service.PipelineService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * ExperimentController
 *
 * REST endpoints for running experiments, viewing results, and transcript preview.
 *
 * Key fix: POST /api/experiments/run now returns 202 Accepted immediately
 * and fires experiments asynchronously. The original synchronous approach
 * blocked the HTTP thread for 3+ minutes, causing AsyncRequestNotUsableException
 * when the client closed the connection.
 *
 * Package : edu.utem.ftmk.masakgramprompt.controller
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ExperimentController {

    private static final Logger log = LoggerFactory.getLogger(ExperimentController.class);

    private final PipelineService       pipelineService;
    private final ExperimentRepository  experimentRepo;
    private final TranscriptRepository  transcriptRepo;

    public ExperimentController(PipelineService pipelineService,
                                ExperimentRepository experimentRepo,
                                TranscriptRepository transcriptRepo) {
        this.pipelineService = pipelineService;
        this.experimentRepo  = experimentRepo;
        this.transcriptRepo  = transcriptRepo;
    }

    /**
     * POST /api/experiments/run
     *
     * Accepts { modelId, techniqueIds:[1,2,3,4] }.
     *
     * Changed: no longer takes a single transcriptId. Instead, runs every
     * selected technique against ALL transcripts in the database for the
     * chosen model. This matches the updated workflow — the user picks a
     * model and technique(s) once, and the system processes the full set
     * of transcripts automatically rather than one at a time.
     *
     * Duplicate guard: for every (transcript, technique) pair, existsFor()
     * is checked before queuing. Combinations already run (any status —
     * completed, running, or pending) are skipped, so re-clicking Run with
     * the same model+technique selection is safe and only fills in gaps
     * (e.g. transcripts added later, or experiments deleted and needing
     * a fresh run).
     *
     * ragEnabled is read from the request but the RAG checkbox in the UI
     * is currently a placeholder only — see index.html comment. Wiring
     * remains intact in PipelineService/ExperimentRepository for when
     * RAG is revisited, but this project phase does not use it.
     */
    @PostMapping("/experiments/run")
    public ResponseEntity<Map<String, Object>> run(@RequestBody ExperimentRequest request) {

        List<Map<String, Object>> allTranscripts = transcriptRepo.findAllForDashboard();
        if (allTranscripts.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of(
                "status", "error",
                "message", "No transcripts found in the database."
            ));
        }

        boolean ragEnabled = request.isRagEnabled();
        int queuedCount  = 0;
        int skippedCount = 0;
        List<Integer> failedTranscripts = new ArrayList<>();

        for (Map<String, Object> t : allTranscripts) {
            int transcriptId = (Integer) t.get("transcriptId");

            String transcriptText;
            try {
                transcriptText = loadTranscriptText(transcriptId);
            } catch (Exception e) {
                // Skip transcripts whose file can't be read, but keep going
                // for the rest — report which ones failed at the end.
                failedTranscripts.add(transcriptId);
                continue;
            }

            for (int techniqueId : request.getTechniqueIds()) {
                // Skip if this exact (transcript, model, technique, rag) combo
                // already exists — regardless of its current status. This is
                // the check that prevents re-running combos already done.
                if (experimentRepo.existsFor(
                        transcriptId, request.getModelId(), techniqueId, ragEnabled)) {
                    skippedCount++;
                    continue;
                }
                // Insert the row right here, synchronously, so all queued
                // experiments are immediately visible in the DB as 'pending'
                // — not just the one currently executing. Only the actual
                // LLM call + result handling is deferred to the bounded
                // executor (see AsyncExecutorConfig / experimentExecutor).
                int experimentId = experimentRepo.insert(
                    transcriptId, request.getModelId(), techniqueId, ragEnabled);
                pipelineService.runQueuedExperimentAsync(
                    experimentId,
                    transcriptId,
                    transcriptText,
                    request.getModelId(),
                    techniqueId,
                    ragEnabled);
                queuedCount++;
            }
        }

        Map<String, Object> response = new HashMap<>();
        response.put("status",  "accepted");
        response.put("queued",  queuedCount);
        response.put("skipped", skippedCount);
        response.put("transcriptsProcessed", allTranscripts.size());
        response.put("transcriptsFailedToLoad", failedTranscripts);
        response.put("message", queuedCount == 0
            ? "All selected model+technique combinations already exist for every transcript."
            : queuedCount + " experiment(s) queued across " + allTranscripts.size() +
              " transcript(s). " + skippedCount + " combination(s) already existed and were skipped.");

        log.info("BATCH RUN STARTED: {} experiment(s) queued, {} skipped (already existed), {} transcript(s) failed to load",
            queuedCount, skippedCount, failedTranscripts.size());

        return ResponseEntity.accepted().body(response);
    }

    /**
     * GET /api/experiments/transcript/{transcriptId}
     * Returns experiment rows (with model/technique names) for the status grid.
     */
    @GetMapping("/experiments/transcript/{transcriptId}")
    public List<Experiment> getByTranscript(@PathVariable int transcriptId) {
        return experimentRepo.findByTranscriptId(transcriptId);
    }

    /**
     * GET /api/experiments/progress?modelId=1&techniqueIds=1,2,3,4
     *
     * Returns per-technique completion counts across all transcripts for the
     * given model, so the UI can show "X / 40 transcripts done" per technique
     * instead of a single-transcript status grid. Used by the redesigned
     * dashboard where the user selects model + technique(s) only, no longer
     * a single transcript.
     */
    @GetMapping("/experiments/progress")
    public ResponseEntity<List<Map<String, Object>>> getProgress(
            @RequestParam int modelId,
            @RequestParam List<Integer> techniqueIds) {

        int totalTranscripts = transcriptRepo.count();
        List<Map<String, Object>> result = new ArrayList<>();

        for (int techniqueId : techniqueIds) {
            String sql =
                "SELECT pt.technique_name, " +
                "COUNT(*) AS total, " +
                "SUM(CASE WHEN e.status='completed' THEN 1 ELSE 0 END) AS completedCount, " +
                "SUM(CASE WHEN e.status='running' THEN 1 ELSE 0 END) AS runningCount, " +
                "SUM(CASE WHEN e.status='pending' THEN 1 ELSE 0 END) AS pendingCount, " +
                "SUM(CASE WHEN e.status='failed' THEN 1 ELSE 0 END) AS failedCount, " +
                "SUM(CASE WHEN nr.json_valid=1 THEN 1 ELSE 0 END) AS jsonValidCount " +
                "FROM experiment e " +
                "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                "LEFT JOIN nutrition_result nr ON nr.experiment_id = e.experiment_id " +
                "WHERE e.model_id = ? AND e.technique_id = ?";

            Map<String, Object> row;
            try {
                row = experimentRepo.getJdbc().queryForMap(sql, modelId, techniqueId);
            } catch (Exception e) {
                row = new LinkedHashMap<>();
                row.put("technique_name", null);
                row.put("total", 0);
            }

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("techniqueId",       techniqueId);
            out.put("techniqueName",     row.get("technique_name"));
            out.put("totalTranscripts",  totalTranscripts);
            out.put("experimentsRun",    nz(row.get("total")));
            out.put("completed",         nz(row.get("completedCount")));
            out.put("running",           nz(row.get("runningCount")));
            out.put("pending",           nz(row.get("pendingCount")));
            out.put("failed",            nz(row.get("failedCount")));
            out.put("jsonValid",         nz(row.get("jsonValidCount")));
            result.add(out);
        }
        return ResponseEntity.ok(result);
    }

    /**
     * GET /api/experiments/{experimentId}/status
     * Single-experiment status check for fine-grained polling.
     */
    @GetMapping("/experiments/{experimentId}/status")
    public ResponseEntity<Map<String, String>> getStatus(@PathVariable int experimentId) {
        try {
            Experiment exp = experimentRepo.findById(experimentId);
            return ResponseEntity.ok(Map.of(
                "experimentId", String.valueOf(experimentId),
                "status",       exp.getStatus()
            ));
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * GET /api/results/model/{modelId}
     * Returns nutrition summary rows across ALL transcripts for one model —
     * used by the redesigned dashboard's "Results — Selected Model" table,
     * since the workflow no longer selects a single transcript.
     */
    @GetMapping("/results/model/{modelId}")
    public List<Map<String, Object>> getResultsByModel(@PathVariable int modelId) {
        String sql =
            "SELECT e.experiment_id, e.status, tr.file_name AS transcript_file, " +
            "t.technique_name, nr.result_id, nr.recipe_name, nr.total_calories, " +
            "nr.total_protein_g, nr.json_valid " +
            "FROM experiment e " +
            "JOIN transcript tr ON e.transcript_id = tr.transcript_id " +
            "JOIN prompt_technique t ON e.technique_id = t.technique_id " +
            "LEFT JOIN nutrition_result nr ON nr.experiment_id = e.experiment_id " +
            "WHERE e.model_id = ? " +
            "ORDER BY e.experiment_id DESC";
        return experimentRepo.getJdbc().query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("experimentId",    rs.getInt("experiment_id"));
            row.put("status",          rs.getString("status"));
            row.put("transcriptFile",  rs.getString("transcript_file"));
            row.put("techniqueName",   rs.getString("technique_name"));
            row.put("recipeName",      rs.getString("recipe_name"));
            row.put("totalCalories",   rs.getObject("total_calories"));
            row.put("totalProteinG",   rs.getObject("total_protein_g"));
            row.put("jsonValid",       rs.getObject("json_valid") != null && rs.getBoolean("json_valid"));
            return row;
        }, modelId);
    }

    /**
     * GET /api/results/transcript/{transcriptId}
     * Returns nutrition summary rows for the results table on the dashboard.
     *
     * Fix: calories/protein shown as null rather than 0 when JSON is invalid,
     * so the UI can display "—" correctly (was returning 0.0 which JavaScript
     * treated as falsy and showed "—" even for valid 0-calorie entries).
     */
    @GetMapping("/results/transcript/{transcriptId}")
    public List<Map<String, Object>> getResultsByTranscript(@PathVariable int transcriptId) {
        String sql =
            "SELECT e.experiment_id, e.status, m.model_name, t.technique_name, " +
            "nr.result_id, nr.recipe_name, nr.total_calories, " +
            "nr.total_protein_g, nr.json_valid " +
            "FROM experiment e " +
            "JOIN llm_model m ON e.model_id = m.model_id " +
            "JOIN prompt_technique t ON e.technique_id = t.technique_id " +
            "LEFT JOIN nutrition_result nr ON nr.experiment_id = e.experiment_id " +
            "WHERE e.transcript_id = ? " +
            "ORDER BY e.experiment_id";
        return experimentRepo.getJdbc().query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("experimentId",  rs.getInt("experiment_id"));
            row.put("status",        rs.getString("status"));
            row.put("modelName",     rs.getString("model_name"));
            row.put("techniqueName", rs.getString("technique_name"));
            row.put("recipeName",    rs.getString("recipe_name"));
            // Use getObject so null is preserved when json_valid=false
            row.put("totalCalories", rs.getObject("total_calories"));
            row.put("totalProteinG", rs.getObject("total_protein_g"));
            row.put("jsonValid",     rs.getObject("json_valid") != null && rs.getBoolean("json_valid"));
            return row;
        }, transcriptId);
    }

    /**
     * GET /api/transcripts
     * Returns all transcripts for the dashboard dropdown.
     */
    @GetMapping("/transcripts")
    public List<Map<String, Object>> getAllTranscripts() {
        return transcriptRepo.findAllForDashboard();
    }

    /**
     * GET /api/transcripts/{transcriptId}/preview
     * Returns transcript text and language tag for the preview box.
     *
     * Fix: file_path resolution now works whether the path is absolute or
     * relative to user.dir, matching PromptService behaviour.
     */
    @GetMapping("/transcripts/{transcriptId}/preview")
    public ResponseEntity<Map<String, Object>> getTranscriptPreview(
            @PathVariable int transcriptId) {

        Map<String, Object> response = new LinkedHashMap<>();
        try {
            String filePath = transcriptRepo.getFilePath(transcriptId);
            String content  = readTranscriptFile(filePath);

            // Split on the === separator to get just the transcript text
            String[] parts = content.split("=====+");
            String text    = parts.length > 1 ? parts[parts.length - 1].trim() : content.trim();

            // Extract language from header
            String lang = "ms";
            for (String line : content.split("\n")) {
                if (line.startsWith("Language")) {
                    String[] kv = line.split(":", 2);
                    if (kv.length == 2) lang = kv[1].trim();
                    break;
                }
            }

            response.put("text",     text);
            response.put("language", lang);
            response.put("charCount", text.length());
        } catch (Exception e) {
            response.put("text",     "Could not load transcript: " + e.getMessage());
            response.put("language", "ms");
            response.put("charCount", 0);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/fact-sheet/{experimentId}
     * Full experiment details including ingredients for the fact-sheet page.
     */
    @GetMapping("/fact-sheet/{experimentId}")
    public ResponseEntity<Map<String, Object>> getFactSheet(
            @PathVariable int experimentId) {

        String sql =
            "SELECT e.experiment_id, e.status, e.transcript_id, " +
            "m.model_name, t.technique_name, tr.file_name AS transcript_file, " +
            "nr.result_id, nr.recipe_name, nr.servings_estimated, " +
            "nr.total_calories, nr.total_fat_g, nr.total_saturated_fat_g, " +
            "nr.total_cholesterol_mg, nr.total_sodium_mg, nr.total_carbohydrate_g, " +
            "nr.total_fiber_g, nr.total_sugars_g, nr.total_protein_g, " +
            "nr.raw_json_output, nr.json_valid " +
            "FROM experiment e " +
            "JOIN llm_model m ON e.model_id = m.model_id " +
            "JOIN prompt_technique t ON e.technique_id = t.technique_id " +
            "JOIN transcript tr ON e.transcript_id = tr.transcript_id " +
            "LEFT JOIN nutrition_result nr ON nr.experiment_id = e.experiment_id " +
            "WHERE e.experiment_id = ?";

        List<Map<String, Object>> rows = experimentRepo.getJdbc().query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();

            Map<String, Object> exp = new LinkedHashMap<>();
            exp.put("experimentId",   rs.getInt("experiment_id"));
            exp.put("transcriptId",    rs.getInt("transcript_id"));
            exp.put("status",         rs.getString("status"));
            exp.put("modelName",      rs.getString("model_name"));
            exp.put("techniqueName",  rs.getString("technique_name"));
            exp.put("transcriptFile", rs.getString("transcript_file"));
            row.put("experiment", exp);

            if (rs.getObject("result_id") != null) {
                Map<String, Object> nr = new LinkedHashMap<>();
                nr.put("resultId",           rs.getInt("result_id"));
                nr.put("recipeName",         rs.getString("recipe_name"));
                nr.put("servingsEstimated",  rs.getInt("servings_estimated"));
                nr.put("totalCalories",      rs.getObject("total_calories"));
                nr.put("totalFatG",          rs.getObject("total_fat_g"));
                nr.put("totalSaturatedFatG", rs.getObject("total_saturated_fat_g"));
                nr.put("totalCholesterolMg", rs.getObject("total_cholesterol_mg"));
                nr.put("totalSodiumMg",      rs.getObject("total_sodium_mg"));
                nr.put("totalCarbohydrateG", rs.getObject("total_carbohydrate_g"));
                nr.put("totalFiberG",        rs.getObject("total_fiber_g"));
                nr.put("totalSugarsG",       rs.getObject("total_sugars_g"));
                nr.put("totalProteinG",      rs.getObject("total_protein_g"));
                nr.put("rawJsonOutput",      rs.getString("raw_json_output"));
                nr.put("jsonValid",          rs.getBoolean("json_valid"));
                row.put("nutritionResult", nr);
            } else {
                row.put("nutritionResult", null);
            }
            return row;
        }, experimentId);

        if (rows.isEmpty()) return ResponseEntity.notFound().build();

        Map<String, Object> result = rows.get(0);

        // Load ingredients
        @SuppressWarnings("unchecked")
        Map<String, Object> nr = (Map<String, Object>) result.get("nutritionResult");
        if (nr != null) {
            Integer resultId = (Integer) nr.get("resultId");
            List<Map<String, Object>> ings = experimentRepo.getJdbc().query(
                "SELECT * FROM ingredient_result WHERE result_id = ? ORDER BY ingredient_id",
                (rs, rowNum) -> {
                    Map<String, Object> ing = new LinkedHashMap<>();
                    ing.put("ingredientId",       rs.getInt("ingredient_id"));
                    ing.put("nameOriginal",        rs.getString("name_original"));
                    ing.put("nameEn",              rs.getString("name_en"));
                    ing.put("quantityValue",       rs.getObject("quantity_value"));
                    ing.put("unitOriginal",        rs.getString("unit_original"));
                    ing.put("unitEn",              rs.getString("unit_en"));
                    ing.put("estimatedWeightG",    rs.getObject("estimated_weight_g"));
                    ing.put("calories",            rs.getObject("calories"));
                    ing.put("proteinG",            rs.getObject("protein_g"));
                    ing.put("totalFatG",           rs.getObject("total_fat_g"));
                    ing.put("totalCarbohydrateG",  rs.getObject("total_carbohydrate_g"));
                    ing.put("sodiumMg",            rs.getObject("sodium_mg"));
                    ing.put("isHallucinated",      rs.getBoolean("is_hallucinated"));
                    return ing;
                }, resultId);
            result.put("ingredients", ings);
        } else {
            result.put("ingredients", new ArrayList<>());
        }

        return ResponseEntity.ok(result);
    }

    /**
     * GET /api/results/all
     * Returns all experiment results for the Results page table.
     */
    @GetMapping("/results/all")
    public List<Map<String, Object>> getAllResults() {
        String sql =
            "SELECT e.experiment_id, e.status, " +
            "m.model_name, t.technique_name, tr.file_name AS transcript_file, " +
            "nr.recipe_name, nr.total_calories, nr.total_protein_g, nr.json_valid " +
            "FROM experiment e " +
            "JOIN llm_model m ON e.model_id = m.model_id " +
            "JOIN prompt_technique t ON e.technique_id = t.technique_id " +
            "JOIN transcript tr ON e.transcript_id = tr.transcript_id " +
            "LEFT JOIN nutrition_result nr ON nr.experiment_id = e.experiment_id " +
            "ORDER BY e.experiment_id DESC";
        return experimentRepo.getJdbc().query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("experimentId",   rs.getInt("experiment_id"));
            row.put("status",         rs.getString("status"));
            row.put("modelName",      rs.getString("model_name"));
            row.put("techniqueName",  rs.getString("technique_name"));
            row.put("transcriptFile", rs.getString("transcript_file"));
            row.put("recipeName",     rs.getString("recipe_name"));
            row.put("totalCalories",  rs.getObject("total_calories"));
            row.put("totalProteinG",  rs.getObject("total_protein_g"));
            row.put("jsonValid",      rs.getObject("json_valid") != null && rs.getBoolean("json_valid"));
            return row;
        });
    }

    /**
     * GET /api/stats
     * Dashboard summary counters.
     */
    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total",       experimentRepo.getJdbc().queryForObject(
                                     "SELECT COUNT(*) FROM experiment", Integer.class));
        stats.put("completed",   experimentRepo.getJdbc().queryForObject(
                                     "SELECT COUNT(*) FROM experiment WHERE status='completed'", Integer.class));
        stats.put("jsonValid",   experimentRepo.getJdbc().queryForObject(
                                     "SELECT COUNT(*) FROM nutrition_result WHERE json_valid=1", Integer.class));
        stats.put("transcripts", experimentRepo.getJdbc().queryForObject(
                                     "SELECT COUNT(*) FROM transcript", Integer.class));
        stats.put("reels",       experimentRepo.getJdbc().queryForObject(
                                     "SELECT COUNT(*) FROM reel", Integer.class));
        return stats;
    }



    /**
     * DELETE /api/experiments/{experimentId}
     * Fully removes an experiment and all its results (ingredient_result, nutrition_result, experiment row).
     * Used by the UI delete button on partial/failed/invalid experiments.
     */
    @DeleteMapping("/experiments/{experimentId}")
    public ResponseEntity<Map<String, Object>> deleteExperiment(@PathVariable int experimentId) {
        try {
            // Delete child rows first (FK order)
            experimentRepo.getJdbc().update(
                "DELETE ir FROM ingredient_result ir " +
                "JOIN nutrition_result nr ON ir.result_id = nr.result_id " +
                "WHERE nr.experiment_id = ?", experimentId);
            experimentRepo.getJdbc().update(
                "DELETE FROM nutrition_result WHERE experiment_id = ?", experimentId);
            experimentRepo.getJdbc().update(
                "DELETE FROM experiment WHERE experiment_id = ?", experimentId);
            return ResponseEntity.ok(Map.of("status", "deleted", "experimentId", experimentId));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "status", "error", "message", e.getMessage()));
        }
    }

    /**
     * POST /api/experiments/{experimentId}/rerun
     * Deletes old results, resets status, and immediately re-queues the experiment
     * asynchronously. Bypasses the existsFor duplicate guard since the row already exists.
     */
    @PostMapping("/experiments/{experimentId}/rerun")
    public ResponseEntity<Map<String, Object>> rerun(@PathVariable int experimentId) {
        try {
            // Step 1: Delete ingredient_result rows (FK)
            experimentRepo.getJdbc().update(
                "DELETE ir FROM ingredient_result ir " +
                "JOIN nutrition_result nr ON ir.result_id = nr.result_id " +
                "WHERE nr.experiment_id = ?", experimentId);
            // Step 2: Delete nutrition_result
            experimentRepo.getJdbc().update(
                "DELETE FROM nutrition_result WHERE experiment_id = ?", experimentId);
            // Step 3: Load experiment info needed to re-run
            java.util.Map<String, Object> expRow = experimentRepo.getJdbc().queryForMap(
                "SELECT transcript_id, model_id, technique_id FROM experiment WHERE experiment_id = ?",
                experimentId);
            int transcriptId = ((Number) expRow.get("transcript_id")).intValue();
            int modelId      = ((Number) expRow.get("model_id")).intValue();
            int techniqueId  = ((Number) expRow.get("technique_id")).intValue();
            // Step 4: Reset status to pending
            experimentRepo.getJdbc().update(
                "UPDATE experiment SET status = 'pending', executed_at = NULL WHERE experiment_id = ?",
                experimentId);
            // Step 5: Load transcript text and re-queue (bypass existsFor by using service directly)
            String transcriptText = loadTranscriptText(transcriptId);
            pipelineService.rerunExperimentAsync(experimentId, transcriptText, modelId, techniqueId);
            return ResponseEntity.accepted().body(Map.of(
                "status", "requeued", "experimentId", experimentId));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(Map.of(
                "status", "error", "message", e.getMessage()));
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Null-safe conversion of a COUNT/SUM result to int (SUM can return NULL on zero rows). */
    private int nz(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }

    /**
     * Loads transcript text from a file path, stripping the Faster-Whisper header.
     * Resolves relative paths from user.dir (Eclipse project root).
     */
    private String loadTranscriptText(int transcriptId) throws IOException {
        String filePath = transcriptRepo.getFilePath(transcriptId);
        String content  = readTranscriptFile(filePath);
        String[] parts  = content.split("=====+");
        if (parts.length > 1) return parts[parts.length - 1].trim();
        return content.trim();
    }

    private String readTranscriptFile(String filePath) throws IOException {
        // Absolute path — use directly
        if (Paths.get(filePath).isAbsolute()) {
            return Files.readString(Paths.get(filePath), StandardCharsets.UTF_8);
        }
        // Relative — resolve from project root
        return Files.readString(
            Paths.get(System.getProperty("user.dir"), filePath),
            StandardCharsets.UTF_8);
    }
}