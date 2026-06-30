package edu.utem.ftmk.masakgramprompt.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.databind.JsonNode;

@Repository
public class IngredientResultRepository {

    private final JdbcTemplate jdbc;

    public IngredientResultRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts all ingredients, skipping any row whose name is just the dish's
     * own recipe_name repeated (case-insensitive, trimmed comparison).
     *
     * Fix: seen in the "Watan Horse" experiment — the model's ingredients
     * array contained an entry with ingredient_name_en literally equal to
     * "Watan Horse", which is the dish title (stated explicitly in the
     * transcript: "today we are making Watan horse"), not a real ingredient.
     * The model correctly extracted the dish name from the transcript but
     * misclassified WHERE it belongs in the JSON schema — putting it in the
     * ingredients array instead of (or in addition to) recipe_name.
     *
     * This is a structural misclassification, not pure hallucination, and is
     * detectable without touching the database schema or prompt files: if an
     * "ingredient" name exactly matches the recipe name for the same result,
     * it is almost certainly the dish title leaking into the wrong field
     * rather than a genuine ingredient, so it is dropped before insertion
     * rather than stored as if it were real ingredient data.
     */
    public void insertAll(int resultId, JsonNode ingredientsArray, String recipeName) {
        if (ingredientsArray == null || !ingredientsArray.isArray()) return;

        String normalisedRecipeName = recipeName == null ? "" : recipeName.trim().toLowerCase();

        String sql = "INSERT INTO ingredient_result (" +
            "result_id, name_original, name_en, quantity_value, " +
            "unit_original, unit_en, estimated_weight_g, " +
            "calories, total_fat_g, saturated_fat_g, cholesterol_mg, sodium_mg, " +
            "total_carbohydrate_g, dietary_fiber_g, total_sugars_g, protein_g, " +
            "vitamin_d_mcg, calcium_mg, iron_mg, potassium_mg, is_hallucinated) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

        for (JsonNode ing : ingredientsArray) {
            String nameOriginal = ing.path("ingredient_name_original").asText("").trim();
            String nameEn       = ing.path("ingredient_name_en").asText("").trim();

            // Skip rows that are just the dish name repeated as an "ingredient".
            if (!normalisedRecipeName.isEmpty()
                    && (nameOriginal.toLowerCase().equals(normalisedRecipeName)
                        || nameEn.toLowerCase().equals(normalisedRecipeName))) {
                continue;
            }

            // quantity_value may be string like "secukup rasa" — handle gracefully
            double quantityValue = 0;
            JsonNode qv = ing.path("quantity_value");
            if (qv.isNumber()) quantityValue = qv.asDouble();

            jdbc.update(sql,
                resultId,
                // If original name is blank, fall back to English name so ingredient is visible in UI
                nameOriginal.isBlank() ? nameEn : nameOriginal,
                nameEn,
                quantityValue,
                ing.path("quantity_unit_original").asText(""),
                ing.path("quantity_unit_en").asText(""),
                ing.path("estimated_weight_g").asDouble(0),
                ing.path("calories").asDouble(0),
                ing.path("total_fat_g").asDouble(0),
                ing.path("saturated_fat_g").asDouble(0),
                ing.path("cholesterol_mg").asDouble(0),
                ing.path("sodium_mg").asDouble(0),
                ing.path("total_carbohydrate_g").asDouble(0),
                ing.path("dietary_fiber_g").asDouble(0),
                ing.path("total_sugars_g").asDouble(0),
                ing.path("protein_g").asDouble(0),
                ing.path("vitamin_d_mcg").asDouble(0),
                ing.path("calcium_mg").asDouble(0),
                ing.path("iron_mg").asDouble(0),
                ing.path("potassium_mg").asDouble(0),
                false  // is_hallucinated defaults to false — human annotator sets this later
            );
        }
    }

    /** Legacy overload — no recipe name available, so no dish-name filtering occurs. */
    public void insertAll(int resultId, JsonNode ingredientsArray) {
        insertAll(resultId, ingredientsArray, null);
    }
}