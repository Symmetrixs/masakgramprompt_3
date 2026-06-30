package edu.utem.ftmk.masakgramprompt.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * HallucinationController
 *
 * Runs the post-hoc hallucination comparison pass: for every ingredient_result
 * row, checks whether its name (name_en, falling back to name_original) has a
 * matching entry in ground_truth_ingredient for that same transcript. If no
 * match is found, the ingredient is flagged is_hallucinated = true.
 *
 * Deliberately decoupled from experiment execution — every ingredient_result
 * row is inserted with is_hallucinated = false by default (see
 * IngredientResultRepository), and this batch pass is the only thing that
 * ever updates that flag afterwards. This keeps the experiment-running phase
 * completely independent of whether ground truth has been uploaded yet,
 * matching Dr. Emaliana's confirmation that the flag must be computed
 * programmatically by comparing against ground truth, not set live.
 *
 * Matching rule: case-insensitive, trimmed comparison on name_en first; if
 * either side has a blank name_en, falls back to name_original. This is a
 * straightforward exact/substring match — see class comment on
 * isMatch() for the exact logic.
 *
 * Package : edu.utem.ftmk.masakgramprompt.controller
 */
@RestController
@RequestMapping("/api/hallucination")
@CrossOrigin(origins = "*")
public class HallucinationController {

    private final JdbcTemplate jdbc;

    public HallucinationController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * POST /api/hallucination/run
     *
     * Runs the full comparison pass across every ingredient_result row that
     * belongs to a completed experiment. For each one, looks up the ground
     * truth ingredients for that experiment's transcript (via
     * experiment -> transcript -> ground_truth_reel -> ground_truth_ingredient)
     * and decides hallucinated/not.
     *
     * If a transcript has no ground_truth_reel row at all yet (ground truth
     * not uploaded), every ingredient for that transcript is skipped — not
     * marked hallucinated by default, since "no ground truth available" and
     * "ingredient doesn't match ground truth" are different things. The
     * skipped count is reported separately so it's clear those rows still
     * need a real check once ground truth exists.
     */
    @PostMapping("/run")
    public Map<String, Object> run() {

        // Pull every ingredient_result row needing a check, along with its
        // transcript_id (via nutrition_result -> experiment) so we know which
        // ground_truth_reel to compare against.
        String pullSql =
            "SELECT ir.ingredient_id, ir.name_original, ir.name_en, e.transcript_id " +
            "FROM ingredient_result ir " +
            "JOIN nutrition_result nr ON ir.result_id = nr.result_id " +
            "JOIN experiment e        ON nr.experiment_id = e.experiment_id " +
            "WHERE e.status = 'completed'";

        List<Map<String, Object>> ingredientRows = jdbc.queryForList(pullSql);

        int checked = 0, hallucinated = 0, notHallucinated = 0, skippedNoGt = 0;

        // Cache ground truth name sets per transcript so we don't re-query
        // the same transcript's ground truth for every one of its ingredients.
        Map<Integer, Set<String>> gtNameCache = new HashMap<>();

        for (Map<String, Object> row : ingredientRows) {
            int ingredientId   = ((Number) row.get("ingredient_id")).intValue();
            int transcriptId   = ((Number) row.get("transcript_id")).intValue();
            String nameOriginal = (String) row.get("name_original");
            String nameEn        = (String) row.get("name_en");

            Set<String> gtNames = gtNameCache.computeIfAbsent(transcriptId, this::loadGroundTruthNames);

            if (gtNames == null) {
                // No ground_truth_reel exists yet for this transcript — skip,
                // don't guess. is_hallucinated is left untouched (stays false
                // from insert time) until ground truth is actually uploaded.
                skippedNoGt++;
                continue;
            }

            boolean matched = isMatch(nameEn, nameOriginal, gtNames);
            jdbc.update("UPDATE ingredient_result SET is_hallucinated = ? WHERE ingredient_id = ?",
                !matched, ingredientId);

            checked++;
            if (matched) notHallucinated++; else hallucinated++;
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("totalIngredientRows", ingredientRows.size());
        response.put("checked",             checked);
        response.put("hallucinated",         hallucinated);
        response.put("notHallucinated",      notHallucinated);
        response.put("skippedNoGroundTruth", skippedNoGt);
        response.put("hallucinationRatePct",
            checked == 0 ? 0.0 : Math.round((hallucinated * 10000.0) / checked) / 100.0);
        return response;
    }

    /**
     * GET /api/hallucination/stats
     *
     * Aggregated breakdown for the analytics view — overall counts plus a
     * per model × technique grid of hallucination rate, computed from
     * whatever is_hallucinated values are currently stored (i.e. reflects
     * the last time /run was executed, not a live recalculation).
     */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();

        Map<String, Object> overall = jdbc.queryForMap(
            "SELECT COUNT(*) AS total, " +
            "SUM(CASE WHEN ir.is_hallucinated = 1 THEN 1 ELSE 0 END) AS hallucinatedCount " +
            "FROM ingredient_result ir " +
            "JOIN nutrition_result nr ON ir.result_id = nr.result_id " +
            "JOIN experiment e        ON nr.experiment_id = e.experiment_id " +
            "WHERE e.status = 'completed'");
        result.put("totalIngredients",       nz(overall.get("total")));
        result.put("totalHallucinated",      nz(overall.get("hallucinatedCount")));

        List<Map<String, Object>> byCondition = jdbc.queryForList(
            "SELECT m.model_name, pt.technique_name, " +
            "COUNT(*) AS total, " +
            "SUM(CASE WHEN ir.is_hallucinated = 1 THEN 1 ELSE 0 END) AS hallucinatedCount " +
            "FROM ingredient_result ir " +
            "JOIN nutrition_result nr ON ir.result_id = nr.result_id " +
            "JOIN experiment e        ON nr.experiment_id = e.experiment_id " +
            "JOIN llm_model m         ON e.model_id = m.model_id " +
            "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
            "WHERE e.status = 'completed' " +
            "GROUP BY m.model_name, pt.technique_name " +
            "ORDER BY m.model_name, pt.technique_name");

        List<Map<String, Object>> grid = new ArrayList<>();
        for (Map<String, Object> row : byCondition) {
            int total  = nz(row.get("total"));
            int halluc = nz(row.get("hallucinatedCount"));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("modelName",      row.get("model_name"));
            out.put("techniqueName",  row.get("technique_name"));
            out.put("total",          total);
            out.put("hallucinated",   halluc);
            out.put("ratePct",        total == 0 ? 0.0 : Math.round((halluc * 10000.0) / total) / 100.0);
            grid.add(out);
        }
        result.put("byCondition", grid);

        // How many transcripts still have no ground truth at all (informational)
        Integer transcriptsWithoutGt = jdbc.queryForObject(
            "SELECT COUNT(*) FROM transcript t " +
            "LEFT JOIN ground_truth_reel gtr ON gtr.transcript_id = t.transcript_id " +
            "WHERE gtr.gt_reel_id IS NULL", Integer.class);
        result.put("transcriptsWithoutGroundTruth", transcriptsWithoutGt);

        return result;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Loads the set of ground truth ingredient names (lowercased, trimmed)
     * for a given transcript, combining both name_en and name_original so a
     * match against either field counts. Returns null if no ground_truth_reel
     * row exists yet for this transcript (distinct from an empty set, which
     * would mean ground truth exists but has zero ingredients annotated).
     */
    private Set<String> loadGroundTruthNames(int transcriptId) {
        List<Map<String, Object>> gtReelRows = jdbc.queryForList(
            "SELECT gt_reel_id FROM ground_truth_reel WHERE transcript_id = ?", transcriptId);
        if (gtReelRows.isEmpty()) return null;

        int gtReelId = ((Number) gtReelRows.get(0).get("gt_reel_id")).intValue();
        List<Map<String, Object>> gtIngredients = jdbc.queryForList(
            "SELECT name_original, name_en FROM ground_truth_ingredient WHERE gt_reel_id = ?", gtReelId);

        Set<String> names = new HashSet<>();
        for (Map<String, Object> row : gtIngredients) {
            addNormalized(names, (String) row.get("name_original"));
            addNormalized(names, (String) row.get("name_en"));
        }
        return names;
    }

    private void addNormalized(Set<String> set, String value) {
        if (value != null && !value.isBlank()) {
            set.add(value.trim().toLowerCase());
        }
    }

    /**
     * Decides whether a predicted ingredient matches any ground truth name.
     * Case-insensitive, trimmed, and allows substring containment in either
     * direction (e.g. predicted "garlic" matches ground truth "garlic powder",
     * and predicted "bawang putih cincang" matches ground truth "bawang putih")
     * since LLMs and annotators don't always phrase ingredient names identically.
     */
    private boolean isMatch(String predNameEn, String predNameOriginal, Set<String> gtNames) {
        String a = normalize(predNameEn);
        String b = normalize(predNameOriginal);
        if (a.isEmpty() && b.isEmpty()) return false;

        for (String gt : gtNames) {
            if (!a.isEmpty() && (gt.contains(a) || a.contains(gt))) return true;
            if (!b.isEmpty() && (gt.contains(b) || b.contains(gt))) return true;
        }
        return false;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private int nz(Object value) {
        return value == null ? 0 : ((Number) value).intValue();
    }
}
