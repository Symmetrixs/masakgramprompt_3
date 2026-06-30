package edu.utem.ftmk.masakgramprompt.controller;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/export")
@CrossOrigin(origins = "*")
public class ExportController {

    private final JdbcTemplate jdbc;

    public ExportController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // --------------------------------------------------------
    // LAYER 3A — JSON Validity Rate (no ground truth needed)
    // --------------------------------------------------------
    @GetMapping("/layer3a")
    public void exportLayer3a(HttpServletResponse response) throws IOException {
        String sql = "SELECT m.model_name, pt.technique_name, e.rag_enabled, " +
                     "COUNT(*) AS total_runs, " +
                     "SUM(CASE WHEN nr.json_valid = TRUE THEN 1 ELSE 0 END) AS valid_count, " +
                     "SUM(CASE WHEN nr.json_valid = FALSE THEN 1 ELSE 0 END) AS invalid_count, " +
                     "ROUND(SUM(CASE WHEN nr.json_valid = TRUE THEN 1 ELSE 0 END) * 100.0 / COUNT(*), 2) AS validity_rate_pct " +
                     "FROM experiment e " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "WHERE e.status = 'completed' " +
                     "GROUP BY m.model_name, pt.technique_name, e.rag_enabled " +
                     "ORDER BY m.model_name, pt.technique_name";

        writeCsv(response, "layer3a_json_validity.csv", sql,
            new String[]{"model_name", "technique_name", "rag_enabled",
                         "total_runs", "valid_count", "invalid_count", "validity_rate_pct"});
    }

    // --------------------------------------------------------
    // LAYER 3B — Hallucination Rate
    // --------------------------------------------------------
    @GetMapping("/layer3b")
    public void exportLayer3b(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, ir.name_original AS pred_name_original, " +
                     "ir.name_en AS pred_name_en, ir.is_hallucinated " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "WHERE e.status = 'completed' " +
                     "ORDER BY e.experiment_id, ir.ingredient_id";

        writeCsv(response, "layer3b_hallucination.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "pred_name_original", "pred_name_en", "is_hallucinated"});
    }

    // --------------------------------------------------------
    // LAYER 1A — Exact Match (needs ground truth)
    // Fix: added gt_unit_en column (was missing, causing evaluate.py to fail)
    // --------------------------------------------------------
    @GetMapping("/layer1a")
    public void exportLayer1a(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, e.transcript_id, r.reel_id_instagram AS video_id, " +
                     "m.model_name, pt.technique_name, e.rag_enabled, " +
                     "gti.name_original AS gt_name_original, gti.name_en AS gt_name_en, " +
                     "gti.quantity_unit_culinary AS gt_unit_original, " +
                     "gti.name_en AS gt_unit_en, " +
                     "ir.name_original AS pred_name_original, ir.name_en AS pred_name_en, " +
                     "ir.unit_original AS pred_unit_original, ir.unit_en AS pred_unit_en " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "JOIN ground_truth_reel gtr ON t.transcript_id = gtr.transcript_id " +
                     "JOIN ground_truth_ingredient gti ON gtr.gt_reel_id = gti.gt_reel_id " +
                     "WHERE e.status = 'completed' " +
                     "ORDER BY e.experiment_id, gti.gt_ingredient_id";

        writeCsv(response, "layer1a_exact_match.csv", sql,
            new String[]{"experiment_id", "transcript_id", "video_id", "model_name",
                         "technique_name", "rag_enabled", "gt_name_original", "gt_name_en",
                         "gt_unit_original", "gt_unit_en",
                         "pred_name_original", "pred_name_en",
                         "pred_unit_original", "pred_unit_en"});
    }

    // --------------------------------------------------------
    // LAYER 1B — Text Similarity (needs ground truth)
    // --------------------------------------------------------
    @GetMapping("/layer1b")
    public void exportLayer1b(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, gti.name_original AS gt_name_original, " +
                     "gti.name_en AS gt_name_en, ir.name_original AS pred_name_original, " +
                     "ir.name_en AS pred_name_en " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "JOIN ground_truth_reel gtr ON t.transcript_id = gtr.transcript_id " +
                     "JOIN ground_truth_ingredient gti ON gtr.gt_reel_id = gti.gt_reel_id " +
                     "WHERE e.status = 'completed' " +
                     "ORDER BY e.experiment_id, gti.gt_ingredient_id";

        writeCsv(response, "layer1b_text_similarity.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "gt_name_original", "gt_name_en",
                         "pred_name_original", "pred_name_en"});
    }

    // --------------------------------------------------------
    // LAYER 2A — Numeric Quantity (needs ground truth)
    // --------------------------------------------------------
    @GetMapping("/layer2a")
    public void exportLayer2a(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, gti.quantity_value_culinary AS gt_quantity_value, " +
                     "gti.estimated_weight_g AS gt_weight_g, " +
                     "ir.quantity_value AS pred_quantity_value, " +
                     "ir.estimated_weight_g AS pred_weight_g " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "JOIN ground_truth_reel gtr ON t.transcript_id = gtr.transcript_id " +
                     "JOIN ground_truth_ingredient gti ON gtr.gt_reel_id = gti.gt_reel_id " +
                     "WHERE e.status = 'completed' AND gti.annotation_layer = 'layer2' " +
                     "ORDER BY e.experiment_id, gti.gt_ingredient_id";

        writeCsv(response, "layer2a_numeric_quantity.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "gt_quantity_value", "gt_weight_g",
                         "pred_quantity_value", "pred_weight_g"});
    }

    // --------------------------------------------------------
    // LAYER 2B — Numeric Nutrition (needs ground truth)
    // --------------------------------------------------------
    @GetMapping("/layer2b")
    public void exportLayer2b(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, gti.calories AS gt_energy_kcal, " +
                     "gti.protein_g AS gt_protein_g, gti.total_fat_g AS gt_fat_g, " +
                     "gti.total_carbohydrate_g AS gt_carbohydrate_g, " +
                     "ir.calories AS pred_energy_kcal, ir.protein_g AS pred_protein_g, " +
                     "ir.total_fat_g AS pred_fat_g, " +
                     "ir.total_carbohydrate_g AS pred_carbohydrate_g " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "JOIN ground_truth_reel gtr ON t.transcript_id = gtr.transcript_id " +
                     "JOIN ground_truth_ingredient gti ON gtr.gt_reel_id = gti.gt_reel_id " +
                     "WHERE e.status = 'completed' AND gti.annotation_layer = 'layer2' " +
                     "ORDER BY e.experiment_id, gti.gt_ingredient_id";

        writeCsv(response, "layer2b_numeric_nutrition.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "gt_energy_kcal", "gt_protein_g", "gt_fat_g",
                         "gt_carbohydrate_g", "pred_energy_kcal", "pred_protein_g",
                         "pred_fat_g", "pred_carbohydrate_g"});
    }

    // --------------------------------------------------------
    // LAYER 2C — Nutrition Totals (needs ground truth)
    // Fix: nr.total_energy_kcal → nr.total_calories (column name in DB)
    // --------------------------------------------------------
    @GetMapping("/layer2c")
    public void exportLayer2c(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, SUM(gti.calories) AS gt_total_energy_kcal, " +
                     "SUM(gti.protein_g) AS gt_total_protein_g, " +
                     "SUM(gti.total_fat_g) AS gt_total_fat_g, " +
                     "SUM(gti.total_carbohydrate_g) AS gt_total_carbohydrate_g, " +
                     "nr.total_calories AS pred_total_energy_kcal, " +
                     "nr.total_protein_g AS pred_total_protein_g, " +
                     "nr.total_fat_g AS pred_total_fat_g, " +
                     "nr.total_carbohydrate_g AS pred_total_carbohydrate_g " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ground_truth_reel gtr ON t.transcript_id = gtr.transcript_id " +
                     "JOIN ground_truth_ingredient gti ON gtr.gt_reel_id = gti.gt_reel_id " +
                     "WHERE e.status = 'completed' AND gti.annotation_layer = 'layer2' " +
                     "GROUP BY e.experiment_id, r.reel_id_instagram, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, nr.total_calories, nr.total_protein_g, " +
                     "nr.total_fat_g, nr.total_carbohydrate_g " +
                     "ORDER BY e.experiment_id";

        writeCsv(response, "layer2c_nutrition_totals.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "gt_total_energy_kcal", "gt_total_protein_g",
                         "gt_total_fat_g", "gt_total_carbohydrate_g",
                         "pred_total_energy_kcal", "pred_total_protein_g",
                         "pred_total_fat_g", "pred_total_carbohydrate_g"});
    }

    // --------------------------------------------------------
    // LAYER 3C — Ingredient Detection (needs ground truth)
    //
    // Fix: the previous version joined ingredient_result directly to
    // ground_truth_ingredient via the reel chain, with NO condition
    // linking individual ingredient rows to individual ground truth
    // rows. For a transcript with 9 predicted ingredients and 15 ground
    // truth ingredients, that join produced 9*15=135 rows (every
    // predicted ingredient paired with every ground truth ingredient),
    // and then SUM(CASE WHEN is_hallucinated...) summed across all 135
    // duplicated rows instead of the real 9. Confirmed directly: a
    // sample row showed true_positives=60, false_positives=75, and
    // 60+75=135=9*15 exactly, proving the multiplication.
    //
    // This was fine for Layer 1A/1B (their stated purpose is "one row
    // per ingredient pair" for text-similarity scoring, where a full
    // cross-join is the correct, intended design), but wrong here: this
    // layer's purpose is "TP/FP/FN for precision/recall/F1", which must
    // count each predicted ingredient exactly once, not once per ground
    // truth row it happens to be paired with.
    //
    // Fix: compute true_positives/false_positives directly from
    // ingredient_result (is_hallucinated is already a per-ingredient
    // flag, no ground truth join needed to read it), and get
    // gt_ingredient_count from an independent subquery so its count
    // can't be multiplied by how many predicted ingredients exist.
    // --------------------------------------------------------
    @GetMapping("/layer3c")
    public void exportLayer3c(HttpServletResponse response) throws IOException {
        String sql = "SELECT e.experiment_id, r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, " +
                     "(SELECT COUNT(*) FROM ground_truth_reel gtr2 " +
                     " JOIN ground_truth_ingredient gti2 ON gtr2.gt_reel_id = gti2.gt_reel_id " +
                     " WHERE gtr2.transcript_id = e.transcript_id) AS gt_ingredient_count, " +
                     "COUNT(ir.ingredient_id) AS pred_ingredient_count, " +
                     "SUM(CASE WHEN ir.is_hallucinated = FALSE THEN 1 ELSE 0 END) AS true_positives, " +
                     "SUM(CASE WHEN ir.is_hallucinated = TRUE THEN 1 ELSE 0 END) AS false_positives " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "WHERE e.status = 'completed' " +
                     "GROUP BY e.experiment_id, e.transcript_id, r.reel_id_instagram, m.model_name, pt.technique_name, e.rag_enabled " +
                     "ORDER BY e.experiment_id";

        writeCsv(response, "layer3c_ingredient_detection.csv", sql,
            new String[]{"experiment_id", "video_id", "model_name", "technique_name",
                         "rag_enabled", "gt_ingredient_count", "pred_ingredient_count",
                         "true_positives", "false_positives"});
    }

    // --------------------------------------------------------
    // LAYER 5 — Condition Scores (needs ground truth)
    // Fix: nr.total_energy_kcal → nr.total_calories (column name in DB)
    //
    // Fix: same cross-join bug as Layer 3C above — joining
    // ingredient_result to ground_truth_ingredient with no per-ingredient
    // matching condition multiplied true_positives/false_positives by
    // however many ground truth ingredients existed for that transcript.
    // gt_count and gt_total_kcal are now computed via independent
    // subqueries so they can't be inflated by the predicted-ingredient
    // row count, and true_positives/false_positives come straight from
    // ingredient_result without any ground truth join at all.
    // --------------------------------------------------------
    @GetMapping("/layer5")
    public void exportLayer5(HttpServletResponse response) throws IOException {
        String sql = "SELECT r.reel_id_instagram AS video_id, m.model_name, pt.technique_name, e.rag_enabled, " +
                     "COUNT(ir.ingredient_id) AS pred_count, " +
                     "SUM(CASE WHEN ir.is_hallucinated = FALSE THEN 1 ELSE 0 END) AS true_positives, " +
                     "SUM(CASE WHEN ir.is_hallucinated = TRUE THEN 1 ELSE 0 END) AS false_positives, " +
                     "(SELECT COUNT(*) FROM ground_truth_reel gtr2 " +
                     " JOIN ground_truth_ingredient gti2 ON gtr2.gt_reel_id = gti2.gt_reel_id " +
                     " WHERE gtr2.transcript_id = e.transcript_id " +
                     " AND gti2.annotation_layer = 'layer2') AS gt_count, " +
                     "nr.json_valid, nr.total_calories AS pred_total_kcal, " +
                     "(SELECT SUM(gti3.calories) FROM ground_truth_reel gtr3 " +
                     " JOIN ground_truth_ingredient gti3 ON gtr3.gt_reel_id = gti3.gt_reel_id " +
                     " WHERE gtr3.transcript_id = e.transcript_id " +
                     " AND gti3.annotation_layer = 'layer2') AS gt_total_kcal " +
                     "FROM experiment e " +
                     "JOIN transcript t ON e.transcript_id = t.transcript_id " +
                     "JOIN reel r ON t.reel_id = r.reel_id " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "JOIN nutrition_result nr ON e.experiment_id = nr.experiment_id " +
                     "JOIN ingredient_result ir ON nr.result_id = ir.result_id " +
                     "WHERE e.status = 'completed' " +
                     "GROUP BY e.experiment_id, e.transcript_id, r.reel_id_instagram, m.model_name, pt.technique_name, " +
                     "e.rag_enabled, nr.json_valid, nr.total_calories " +
                     "ORDER BY r.reel_id_instagram, m.model_name, pt.technique_name";

        writeCsv(response, "layer5_condition_scores.csv", sql,
            new String[]{"video_id", "model_name", "technique_name", "rag_enabled",
                         "pred_count", "true_positives", "false_positives", "gt_count",
                         "json_valid", "pred_total_kcal", "gt_total_kcal"});
    }

    // --------------------------------------------------------
    // LAYER 4 — Human Evaluation (Phase 2, placeholder)
    // --------------------------------------------------------
    @GetMapping("/layer4")
    public void exportLayer4(HttpServletResponse response) throws IOException {
        response.setContentType("text/csv");
        response.setHeader("Content-Disposition", "attachment; filename=layer4_human_evaluation.csv");
        PrintWriter writer = response.getWriter();
        writer.println("evaluation_id,result_id,experiment_id,video_id,model_name,technique_name," +
                       "annotator_id,fluency_score,completeness_score,plausibility_score,evaluated_at");
        writer.println("# Human evaluation table not yet created - Phase 2 feature");
        writer.flush();
    }

    // --------------------------------------------------------
    // Shared CSV writer utility
    // --------------------------------------------------------
    private void writeCsv(HttpServletResponse response, String filename,
                           String sql, String[] columns) throws IOException {
        response.setContentType("text/csv");
        response.setHeader("Content-Disposition", "attachment; filename=" + filename);
        PrintWriter writer = response.getWriter();

        writer.println(String.join(",", columns));

        try {
            List<Map<String, Object>> rows = jdbc.queryForList(sql);
            for (Map<String, Object> row : rows) {
                StringBuilder line = new StringBuilder();
                for (int i = 0; i < columns.length; i++) {
                    Object val  = row.get(columns[i]);
                    String cell = val == null ? "" : val.toString();
                    if (cell.contains(",") || cell.contains("\"") || cell.contains("\n")) {
                        cell = "\"" + cell.replace("\"", "\"\"") + "\"";
                    }
                    line.append(cell);
                    if (i < columns.length - 1) line.append(",");
                }
                writer.println(line);
            }
        } catch (Exception e) {
            writer.println("# Error: " + e.getMessage());
        }

        writer.flush();
    }
}