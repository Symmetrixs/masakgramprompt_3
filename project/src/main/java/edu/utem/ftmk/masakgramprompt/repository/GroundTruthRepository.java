package edu.utem.ftmk.masakgramprompt.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GroundTruthRepository
 *
 * Reads ground_truth_reel and ground_truth_ingredient tables.
 * Used by:
 *  1. GroundTruthController  — serves ground truth data to the fact-sheet UI
 *  2. PipelineService (RAG)  — injects ground truth ingredients as context
 *     into the LLM prompt when rag_enabled = true
 *
 * Package : edu.utem.ftmk.masakgramprompt.repository
 */
@Repository
public class GroundTruthRepository {

    private final JdbcTemplate jdbc;

    public GroundTruthRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns all ground truth ingredients for a given transcript_id.
     * Used by the fact-sheet UI to show the reference annotation.
     */
    public List<Map<String, Object>> findByTranscriptId(int transcriptId) {
        String sql =
            "SELECT gti.* " +
            "FROM ground_truth_ingredient gti " +
            "JOIN ground_truth_reel gtr ON gti.gt_reel_id = gtr.gt_reel_id " +
            "WHERE gtr.transcript_id = ? " +
            "ORDER BY gti.gt_ingredient_id";

        return jdbc.query(sql, (rs, rowNum) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("gtIngredientId",      rs.getInt("gt_ingredient_id"));
            row.put("nameOriginal",         rs.getString("name_original"));
            row.put("languageMentioned",    rs.getString("language_mentioned"));
            row.put("nameEn",               rs.getString("name_en"));
            row.put("quantityExpression",   rs.getString("quantity_expression"));
            row.put("quantityCategory",     rs.getString("quantity_category"));
            row.put("quantityUnitCulinary", rs.getString("quantity_unit_culinary"));
            row.put("quantityValueCulinary",rs.getObject("quantity_value_culinary"));
            row.put("estimatedWeightG",     rs.getObject("estimated_weight_g"));
            row.put("calories",             rs.getObject("calories"));
            row.put("totalFatG",            rs.getObject("total_fat_g"));
            row.put("saturatedFatG",        rs.getObject("saturated_fat_g"));
            row.put("cholesterolMg",        rs.getObject("cholesterol_mg"));
            row.put("sodiumMg",             rs.getObject("sodium_mg"));
            row.put("totalCarbohydrateG",   rs.getObject("total_carbohydrate_g"));
            row.put("dietaryFiberG",        rs.getObject("dietary_fiber_g"));
            row.put("totalSugarsG",         rs.getObject("total_sugars_g"));
            row.put("proteinG",             rs.getObject("protein_g"));
            row.put("vitaminDMcg",          rs.getObject("vitamin_d_mcg"));
            row.put("calciumMg",            rs.getObject("calcium_mg"));
            row.put("ironMg",               rs.getObject("iron_mg"));
            row.put("potassiumMg",          rs.getObject("potassium_mg"));
            row.put("annotationLayer",      rs.getString("annotation_layer"));
            row.put("annotatorName",        rs.getString("annotator_name"));
            return row;
        }, transcriptId);
    }

    /**
     * Checks whether ground truth data exists for a given transcript.
     * Used by the Reels tab UI to show ground truth availability.
     */
    public boolean hasGroundTruth(int transcriptId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM ground_truth_reel WHERE transcript_id = ?",
            Integer.class, transcriptId);
        return count != null && count > 0;
    }

    /**
     * Builds a compact RAG context string for a transcript.
     * Injected into the LLM prompt when rag_enabled = true.
     *
     * Format (one line per ingredient):
     *   - <name_original> (<name_en>): <qty_expression>, ~<weight>g,
     *     <calories>kcal, protein <protein_g>g, fat <fat_g>g, carbs <carb_g>g
     *
     * Kept concise so it doesn't overflow the LLM context window.
     */
    public String buildRagContext(int transcriptId) {
        List<Map<String, Object>> ings = findByTranscriptId(transcriptId);
        if (ings.isEmpty()) return "";

        StringBuilder sb = new StringBuilder();
        sb.append("REFERENCE NUTRITIONAL DATA (ground truth annotations for this transcript):\n");
        sb.append("Use the following verified ingredient data to improve your extraction accuracy.\n\n");

        for (Map<String, Object> ing : ings) {
            String nameOrig = str(ing.get("nameOriginal"));
            String nameEn   = str(ing.get("nameEn"));
            String qtyExpr  = str(ing.get("quantityExpression"));
            Object weight   = ing.get("estimatedWeightG");
            Object cal      = ing.get("calories");
            Object protein  = ing.get("proteinG");
            Object fat      = ing.get("totalFatG");
            Object carb     = ing.get("totalCarbohydrateG");

            sb.append("- ").append(nameOrig);
            if (!nameEn.isEmpty() && !nameEn.equalsIgnoreCase(nameOrig)) {
                sb.append(" (").append(nameEn).append(")");
            }
            sb.append(": ");
            if (!qtyExpr.isEmpty()) sb.append(qtyExpr).append(", ");
            if (weight != null) sb.append("~").append(fmt(weight)).append("g, ");
            if (cal     != null) sb.append(fmt(cal)).append("kcal, ");
            if (protein != null) sb.append("protein ").append(fmt(protein)).append("g, ");
            if (fat     != null) sb.append("fat ").append(fmt(fat)).append("g, ");
            if (carb    != null) sb.append("carbs ").append(fmt(carb)).append("g");
            sb.append("\n");
        }
        return sb.toString();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private String fmt(Object o) {
        if (o == null) return "0";
        try {
            double d = Double.parseDouble(o.toString());
            if (d == Math.floor(d)) return String.valueOf((int) d);
            return String.format("%.1f", d);
        } catch (NumberFormatException e) {
            return o.toString();
        }
    }
}