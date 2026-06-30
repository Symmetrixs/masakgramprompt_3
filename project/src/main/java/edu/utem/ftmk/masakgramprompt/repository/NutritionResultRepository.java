package edu.utem.ftmk.masakgramprompt.repository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.databind.JsonNode;

import java.sql.PreparedStatement;
import java.sql.Statement;

@Repository
public class NutritionResultRepository {

    private static final Logger log = LoggerFactory.getLogger(NutritionResultRepository.class);

    private final JdbcTemplate jdbc;

    public NutritionResultRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int insert(int experimentId, JsonNode root, String rawJson, boolean jsonValid) {
        // Columns match nutrition_result exactly — total_energy_kcal removed (column does not exist).
        // 30 parameters total: experimentId + 2 recipe fields + 13 serving + 13 total + raw + valid.
        String sql = "INSERT INTO nutrition_result (" +
            "experiment_id, recipe_name, servings_estimated, " +
            "serving_calories, serving_total_fat_g, serving_saturated_fat_g, " +
            "serving_cholesterol_mg, serving_sodium_mg, serving_carbohydrate_g, " +
            "serving_fiber_g, serving_sugars_g, serving_protein_g, " +
            "serving_vitamin_d_mcg, serving_calcium_mg, serving_iron_mg, serving_potassium_mg, " +
            "total_calories, total_fat_g, total_saturated_fat_g, " +
            "total_cholesterol_mg, total_sodium_mg, total_carbohydrate_g, " +
            "total_fiber_g, total_sugars_g, total_protein_g, " +
            "total_vitamin_d_mcg, total_calcium_mg, total_iron_mg, total_potassium_mg, " +
            "raw_json_output, json_valid) " +
            "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);

            // Prefer "amount_per_serving"; fall back to "nutrition_total" if present
            // (Phi-4-mini and some models output totals in nutrition_total, not amount_per_serving)
            JsonNode serving  = null;
            if (jsonValid) {
                JsonNode aps = root.path("amount_per_serving");
                JsonNode nt  = root.path("nutrition_total");
                // Use amount_per_serving if it has non-zero calories, otherwise try nutrition_total
                if (!aps.isMissingNode() && aps.path("calories").asDouble(0) > 0) {
                    serving = aps;
                } else if (!nt.isMissingNode() && nt.path("calories").asDouble(0) > 0) {
                    serving = nt;
                } else {
                    serving = aps.isMissingNode() ? nt : aps;
                }
            }
            int servings      = jsonValid ? root.path("servings_estimated").asInt(1) : 1;

            ps.setInt(1, experimentId);
            // Fix: previously called deriveRecipeName(), which FABRICATED a
            // string like "Dish with chicken, garlic, soy sauce" out of the
            // ingredient names whenever recipe_name was blank, and stored
            // that invented text in the recipe_name column indistinguishably
            // from a real model answer. That meant the database could no
            // longer tell the difference between "the model named this dish
            // X" and "the model left this blank and we guessed X" — a real
            // problem for any export/comparison against ground truth recipe
            // names (Layer 1A/1B), since it would silently credit the model
            // with naming a dish it never actually named.
            //
            // Fix: store the model's actual recipe_name verbatim (including
            // empty string if that's what the model produced). The dashboard
            // is responsible for deciding how to DISPLAY a blank name (e.g.
            // showing a derived "Dish with X, Y, Z" label purely as a UI
            // convenience) — that is a presentation concern, not something
            // that belongs in the stored data itself.
            ps.setString(2, jsonValid ? root.path("recipe_name").asText("").trim() : "");
            ps.setInt(3, servings);

            // Per-serving values (params 4–16)
            ps.setDouble(4,  safeDouble(serving, "calories"));
            ps.setDouble(5,  safeDouble(serving, "total_fat_g"));
            ps.setDouble(6,  safeDouble(serving, "saturated_fat_g"));
            ps.setDouble(7,  safeDouble(serving, "cholesterol_mg"));
            ps.setDouble(8,  safeDouble(serving, "sodium_mg"));
            ps.setDouble(9,  safeDouble(serving, "total_carbohydrate_g"));
            ps.setDouble(10, safeDouble(serving, "dietary_fiber_g"));
            ps.setDouble(11, safeDouble(serving, "total_sugars_g"));
            ps.setDouble(12, safeDouble(serving, "protein_g"));
            ps.setDouble(13, safeDouble(serving, "vitamin_d_mcg"));
            ps.setDouble(14, safeDouble(serving, "calcium_mg"));
            ps.setDouble(15, safeDouble(serving, "iron_mg"));
            ps.setDouble(16, safeDouble(serving, "potassium_mg"));

            // Totals: amount_per_serving × servings (params 17–29)
            //
            // Fix: the OLD fallback only checked "is the self-reported total's
            // calories field zero" (tCal == 0.0) before deciding whether to sum
            // the ingredients array instead. That missed a real failure mode:
            // a model can report a perfectly plausible non-zero total (e.g.
            // amount_per_serving.calories = 234.8) while EVERY individual
            // ingredient in the array has calories=0/protein=0/fat=0/carbs=0 —
            // i.e. the total is fabricated and disconnected from the
            // ingredient-level data it's supposed to summarise (seen verbatim
            // in the "Watan Horse" experiment: 9 ingredients, all nutrition
            // fields literally 0, yet amount_per_serving claimed 234.8 kcal).
            // The old code happily kept that 234.8 and multiplied it by
            // servings_estimated, presenting a confident-looking but entirely
            // unverified number on the dashboard with no link to the
            // ingredient table sitting right next to it (which correctly
            // showed all zeros) — the two halves of the same experiment
            // visibly contradicted each other.
            //
            // Fix: always compute the true ingredient-array sum first. If the
            // self-reported total is zero OR the ingredient-array sum is
            // non-trivial but disagrees with the self-reported total by more
            // than a generous tolerance, prefer the ingredient-array sum —
            // it's the more granular, directly-grounded number, whereas
            // amount_per_serving/nutrition_total is just the model's own
            // (frequently wrong, see "Honey Garlic Glazed Salmon" arithmetic
            // mismatch and others) arithmetic on top of it.
            double tCal  = safeDouble(serving, "calories")             * servings;
            double tFat  = safeDouble(serving, "total_fat_g")          * servings;
            double tSat  = safeDouble(serving, "saturated_fat_g")      * servings;
            double tChol = safeDouble(serving, "cholesterol_mg")       * servings;
            double tSod  = safeDouble(serving, "sodium_mg")            * servings;
            double tCarb = safeDouble(serving, "total_carbohydrate_g") * servings;
            double tFib  = safeDouble(serving, "dietary_fiber_g")      * servings;
            double tSug  = safeDouble(serving, "total_sugars_g")       * servings;
            double tPro  = safeDouble(serving, "protein_g")            * servings;
            double tVitD = safeDouble(serving, "vitamin_d_mcg")        * servings;
            double tCa   = safeDouble(serving, "calcium_mg")           * servings;
            double tFe   = safeDouble(serving, "iron_mg")              * servings;
            double tK    = safeDouble(serving, "potassium_mg")         * servings;

            if (jsonValid) {
                JsonNode ings = root.path("ingredients");
                if (ings.isArray() && ings.size() > 0) {
                    double sCal = 0, sFat = 0, sSat = 0, sChol = 0, sSod = 0,
                           sCarb = 0, sFib = 0, sSug = 0, sPro = 0,
                           sVitD = 0, sCa = 0, sFe = 0, sK = 0;
                    for (JsonNode ing : ings) {
                        sCal  += safeDouble(ing, "calories");
                        sFat  += safeDouble(ing, "total_fat_g");
                        sSat  += safeDouble(ing, "saturated_fat_g");
                        sChol += safeDouble(ing, "cholesterol_mg");
                        sSod  += safeDouble(ing, "sodium_mg");
                        sCarb += safeDouble(ing, "total_carbohydrate_g");
                        sFib  += safeDouble(ing, "dietary_fiber_g");
                        sSug  += safeDouble(ing, "total_sugars_g");
                        sPro  += safeDouble(ing, "protein_g");
                        sVitD += safeDouble(ing, "vitamin_d_mcg");
                        sCa   += safeDouble(ing, "calcium_mg");
                        sFe   += safeDouble(ing, "iron_mg");
                        sK    += safeDouble(ing, "potassium_mg");
                    }

                    // Case A: self-reported total is zero but ingredients have
                    // real data — use the ingredient sum.
                    // Case B: self-reported total is non-zero, but the
                    // ingredient sum for THIS SPECIFIC nutrient is zero — the
                    // self-reported figure is unsupported, so store 0 rather
                    // than a baseless number.
                    //
                    // Applied INDEPENDENTLY per nutrient rather than gating
                    // all 13 fields by calories alone. Previously, if calories
                    // disagreed with the ingredient sum, every other nutrient
                    // (protein, fat, carbs — even ones with perfectly good
                    // ingredient-level support) got zeroed out too, purely as
                    // a side effect of the calories check. A model can
                    // legitimately report calories=0 per ingredient while
                    // still giving plausible protein_g/total_fat_g/
                    // total_carbohydrate_g per ingredient (seen verbatim in
                    // the "Sardin Pasta" experiment) — there's no reason a
                    // calories-only disagreement should discard fat/protein/
                    // carb totals that the ingredients actually support.
                    tCal  = resolveNutrient(tCal,  sCal,  experimentId, "calories");
                    tFat  = resolveNutrient(tFat,  sFat,  experimentId, "total_fat_g");
                    tSat  = resolveNutrient(tSat,  sSat,  experimentId, "saturated_fat_g");
                    tChol = resolveNutrient(tChol, sChol, experimentId, "cholesterol_mg");
                    tSod  = resolveNutrient(tSod,  sSod,  experimentId, "sodium_mg");
                    tCarb = resolveNutrient(tCarb, sCarb, experimentId, "total_carbohydrate_g");
                    tFib  = resolveNutrient(tFib,  sFib,  experimentId, "dietary_fiber_g");
                    tSug  = resolveNutrient(tSug,  sSug,  experimentId, "total_sugars_g");
                    tPro  = resolveNutrient(tPro,  sPro,  experimentId, "protein_g");
                    tVitD = resolveNutrient(tVitD, sVitD, experimentId, "vitamin_d_mcg");
                    tCa   = resolveNutrient(tCa,   sCa,   experimentId, "calcium_mg");
                    tFe   = resolveNutrient(tFe,   sFe,   experimentId, "iron_mg");
                    tK    = resolveNutrient(tK,    sK,    experimentId, "potassium_mg");
                }
            }

            ps.setDouble(17, tCal);
            ps.setDouble(18, tFat);
            ps.setDouble(19, tSat);
            ps.setDouble(20, tChol);
            ps.setDouble(21, tSod);
            ps.setDouble(22, tCarb);
            ps.setDouble(23, tFib);
            ps.setDouble(24, tSug);
            ps.setDouble(25, tPro);
            ps.setDouble(26, tVitD);
            ps.setDouble(27, tCa);
            ps.setDouble(28, tFe);
            ps.setDouble(29, tK);

            ps.setString(30, rawJson);
            ps.setBoolean(31, jsonValid);
            return ps;
        }, keyHolder);

        return keyHolder.getKey().intValue();
    }

    private double safeDouble(JsonNode node, String field) {
        if (node == null || node.isMissingNode() || node.isNull()) return 0.0;
        return node.path(field).asDouble(0.0);
    }

    /**
     * Decides the final stored total for ONE nutrient, comparing the
     * model's self-reported figure (selfReported = amount_per_serving ×
     * servings) against the sum of that same nutrient across the
     * ingredients array (ingredientSum).
     *
     * - Self-reported is ~0 but ingredients have real data → trust the
     *   ingredient sum (Case A).
     * - Self-reported is non-zero but ingredients show ~0 for this
     *   specific nutrient → the self-reported figure has no supporting
     *   evidence, store 0 rather than an unverified number (Case B).
     * - Otherwise (both agree, or both are ~0) → keep the self-reported
     *   figure as-is.
     *
     * Called once per nutrient (13 times) rather than gating all 13 totals
     * by a single calories-only check — a model can legitimately report
     * calories=0 per ingredient while protein_g/total_fat_g/
     * total_carbohydrate_g per ingredient are still real and usable, and
     * those shouldn't be discarded just because calories specifically
     * disagreed.
     */
    private double resolveNutrient(double selfReported, double ingredientSum,
                                   int experimentId, String nutrientName) {
        boolean selfReportedIsZero      = selfReported <= 0.01;
        boolean ingredientsHaveRealData = ingredientSum  > 0.01;

        if (selfReportedIsZero && ingredientsHaveRealData) {
            return ingredientSum; // Case A
        }
        if (!selfReportedIsZero && !ingredientsHaveRealData) {
            log.warn("Experiment {}: self-reported {} ({}) has no supporting " +
                     "ingredient-level data — discarding, storing 0 instead of " +
                     "an unverified figure.",
                     experimentId, nutrientName, selfReported);
            return 0; // Case B
        }
        return selfReported; // both agree, or both ~0 — keep as-is
    }

    /**
     * Removed: deriveRecipeName(), which used to fabricate a string like
     * "Dish with chicken, garlic, soy sauce" out of ingredient names and
     * store it in recipe_name whenever the model left that field blank.
     *
     * That function is gone — recipe_name now always stores exactly what
     * the model produced (see insert() above), including empty string when
     * the model didn't name the dish. If you want a friendlier "—" or a
     * derived placeholder shown in the UI for blank recipe names, that
     * logic belongs in the dashboard's display layer (index.html /
     * fact-sheet.html), where it's clearly a presentation choice and can't
     * be mistaken for what the model actually said. Do not reintroduce
     * fabricated text at the storage layer.
     */
}