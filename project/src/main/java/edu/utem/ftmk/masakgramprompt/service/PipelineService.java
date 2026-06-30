package edu.utem.ftmk.masakgramprompt.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.utem.ftmk.masakgramprompt.model.LlmModel;
import edu.utem.ftmk.masakgramprompt.model.PromptTechnique;
import edu.utem.ftmk.masakgramprompt.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class PipelineService {

    private static final Logger log = LoggerFactory.getLogger(PipelineService.class);

    private final LlmService                 llmService;
    private final PromptService              promptService;
    private final ExperimentRepository       experimentRepo;
    private final NutritionResultRepository  nutritionRepo;
    private final IngredientResultRepository ingredientRepo;
    private final LlmModelRepository         modelRepo;
    private final PromptTechniqueRepository  techniqueRepo;
    private final GroundTruthRepository      groundTruthRepo;

    private final ObjectMapper objectMapper = new ObjectMapper()
            .configure(JsonParser.Feature.ALLOW_COMMENTS, true)
            .configure(JsonReadFeature.ALLOW_TRAILING_COMMA.mappedFeature(), true)
            .configure(JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true)
            .configure(JsonParser.Feature.ALLOW_SINGLE_QUOTES, true);

    public PipelineService(LlmService llmService, PromptService promptService,
                           ExperimentRepository experimentRepo,
                           NutritionResultRepository nutritionRepo,
                           IngredientResultRepository ingredientRepo,
                           LlmModelRepository modelRepo,
                           PromptTechniqueRepository techniqueRepo,
                           GroundTruthRepository groundTruthRepo) {
        this.llmService      = llmService;
        this.promptService   = promptService;
        this.experimentRepo  = experimentRepo;
        this.nutritionRepo   = nutritionRepo;
        this.ingredientRepo  = ingredientRepo;
        this.modelRepo       = modelRepo;
        this.techniqueRepo   = techniqueRepo;
        this.groundTruthRepo = groundTruthRepo;
    }

    /**
     * Runs the LLM pipeline for an experiment row that the caller has
     * already inserted (status='pending') synchronously. The row exists
     * the moment /experiments/run returns, so the dashboard immediately
     * shows the true 'pending' count instead of rows only appearing one
     * at a time as the bounded executor happens to dequeue them.
     */
    @Async("experimentExecutor")
    public void runQueuedExperimentAsync(int experimentId, int transcriptId, String transcriptText,
                                         int modelId, int techniqueId, boolean ragEnabled) {
        log.info("Experiment {} started (transcript={}, model={}, technique={}, rag={})",
                 experimentId, transcriptId, modelId, techniqueId, ragEnabled);
        runPipeline(experimentId, transcriptId, transcriptText, modelId, techniqueId, ragEnabled);
    }

    @Async("experimentExecutor")
    public void rerunExperimentAsync(int experimentId, String transcriptText,
                                     int modelId, int techniqueId) {
        boolean ragEnabled = false;
        int transcriptId = 0;
        try {
            var exp = experimentRepo.findById(experimentId);
            ragEnabled = exp.isRagEnabled();
            transcriptId = exp.getTranscriptId();
        } catch (Exception ignored) {}
        log.info("Rerun experiment {} started (model={}, technique={}, rag={})",
                 experimentId, modelId, techniqueId, ragEnabled);
        experimentRepo.updateStatus(experimentId, "running");
        runPipeline(experimentId, transcriptId, transcriptText, modelId, techniqueId, ragEnabled);
    }

    /**
     * Max attempts per experiment when the model returns an unusable result
     * (template echo, blank names, or unparseable JSON). The prompt text is
     * never modified between attempts — same system/user prompt is resent
     * as-is, since editing prompt files is not permitted. A second sampling
     * from the model is often enough to escape an echoed scaffold, since
     * generation isn't perfectly deterministic even at low temperature.
     */
    private static final int MAX_ATTEMPTS = 3;

    private void runPipeline(int experimentId, int transcriptId, String transcriptText,
                             int modelId, int techniqueId, boolean ragEnabled) {
        try {
            experimentRepo.updateStatus(experimentId, "running");

            LlmModel        model = modelRepo.findById(modelId);
            PromptTechnique tech  = techniqueRepo.findById(techniqueId);

            String systemPrompt = promptService.load(tech.getSystemPromptFile());
            String userPrompt   = promptService.loadAndFill(tech.getUserPromptFile(), transcriptText);

            // RAG: prepend ground truth context to system prompt
            if (ragEnabled) {
                String ragContext = groundTruthRepo.buildRagContext(transcriptId);
                if (!ragContext.isBlank()) {
                    systemPrompt = ragContext + "\n\n" + systemPrompt;
                    log.info("RAG context injected for experiment {} ({} chars)",
                             experimentId, ragContext.length());
                } else {
                    log.warn("RAG enabled for experiment {} but no ground truth for transcript {}",
                             experimentId, transcriptId);
                }
            }

            String  cleanedJson = "{}";
            boolean jsonValid   = false;
            JsonNode root       = null;

            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                log.info("Sending to {} / {} (rag={}, attempt={}/{})",
                         model.getModelTag(), tech.getTechniqueName(), ragEnabled, attempt, MAX_ATTEMPTS);
                String rawResponse = llmService.chat(model.getModelTag(), systemPrompt, userPrompt);
                log.info("Raw response received for experiment {} (attempt {})", experimentId, attempt);

                cleanedJson = cleanJson(rawResponse);
                root        = null;
                jsonValid   = false;

                try {
                    root      = objectMapper.readTree(cleanedJson);
                    jsonValid = isUsableResult(root);
                    if (jsonValid) {
                        log.info("JSON valid for experiment {} (attempt {})", experimentId, attempt);
                    } else {
                        log.warn("JSON parsed but incomplete/empty (likely template echo) for experiment {} (attempt {})",
                                 experimentId, attempt);
                    }
                } catch (Exception e) {
                    log.warn("JSON parse failed for experiment {} (attempt {}): {} — attempting recovery",
                             experimentId, attempt, e.getMessage());
                    String recovered = attemptTruncationRecovery(cleanedJson);
                    if (recovered != null) {
                        try {
                            root      = objectMapper.readTree(recovered);
                            jsonValid = isUsableResult(root);
                            if (jsonValid) {
                                cleanedJson = recovered;
                                log.info("Recovery succeeded for experiment {} (attempt {})", experimentId, attempt);
                            }
                        } catch (Exception e2) {
                            log.warn("Recovery also failed for experiment {} (attempt {}): {}",
                                     experimentId, attempt, e2.getMessage());
                        }
                    }
                }

                if (jsonValid) break;
                if (attempt < MAX_ATTEMPTS) {
                    log.info("Retrying experiment {} due to unusable result (attempt {} of {})",
                             experimentId, attempt, MAX_ATTEMPTS);
                }
            }

            if (!jsonValid) {
                log.warn("Experiment {} exhausted {} attempts without a usable result — saving last response",
                         experimentId, MAX_ATTEMPTS);
            }

            int resultId = nutritionRepo.insert(experimentId, root, cleanedJson, jsonValid);
            if (jsonValid && root != null) {
                String recipeNameForFiltering = root.path("recipe_name").asText("");
                ingredientRepo.insertAll(resultId, root.path("ingredients"), recipeNameForFiltering);
            }

            experimentRepo.updateStatus(experimentId, "completed");
            log.info("Experiment {} completed — jsonValid={}", experimentId, jsonValid);

        } catch (Exception e) {
            experimentRepo.updateStatus(experimentId, "failed");
            log.error("Experiment {} failed: {}", experimentId, e.getMessage(), e);
        }
    }

    /**
     * A result is "usable" if it has a non-empty ingredients array with at least
     * one ingredient that has a real (non-blank, non-placeholder) name.
     *
     * Fix: recipe_name is NOT required — Phi-4-mini and other models sometimes
     * produce valid ingredient data but leave recipe_name blank. Requiring it
     * caused valid extractions to be marked Invalid (seen in experiments #12, #14).
     *
     * Fix: also reject template-echo responses where the model copies the blank
     * scaffold verbatim — same blank-name check, but now also rejects common
     * placeholder strings ("", "n/a", "none", "unknown", "ingredient") that
     * weaker models sometimes substitute instead of leaving the field empty.
     */
    private boolean isUsableResult(JsonNode root) {
        if (root == null || root.isEmpty()) return false;
        if (!root.has("ingredients") || !root.path("ingredients").isArray()) return false;
        if (root.path("ingredients").size() == 0) return false;
        for (JsonNode ing : root.path("ingredients")) {
            String nameOrig = ing.path("ingredient_name_original").asText("").trim().toLowerCase();
            String nameEn   = ing.path("ingredient_name_en").asText("").trim().toLowerCase();
            if (isRealName(nameOrig) || isRealName(nameEn)) return true;
        }
        return false;
    }

    private static final java.util.Set<String> PLACEHOLDER_NAMES = java.util.Set.of(
            "", "n/a", "na", "none", "unknown", "ingredient", "ingredient_name",
            "string", "null", "-", "tbd");

    private boolean isRealName(String name) {
        return name != null && !PLACEHOLDER_NAMES.contains(name);
    }

    private String cleanJson(String raw) {
        if (raw == null) return "{}";
        String s = raw.trim();
        if (s.startsWith("```json")) s = s.substring(7);
        else if (s.startsWith("```"))  s = s.substring(3);
        if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        s = s.trim();
        if (s.endsWith("\\n\"")) s = s.substring(0, s.length() - 3);
        if (s.endsWith("\""))    s = s.substring(0, s.length() - 1);
        s = s.trim();
        s = s.replaceAll("(?m)//[^\n]*", "");
        s = s.replaceAll("(?m)#[^\n]*",  "");
        s = s.replaceAll("/\\*[^*]*\\*+(?:[^/*][^*]*\\*+)*/", "");
        s = s.replaceAll("\\bTrue\\b",  "true");
        s = s.replaceAll("\\bFalse\\b", "false");
        s = s.replaceAll("\\bNone\\b",  "null");
        // Strips a trailing unit word directly after a number, e.g. "500 g" -> "500"
        // AND the zero-space form "500g" -> "500" (model sometimes omits the space
        // entirely). Previously this only matched when at least one space was
        // present (\\s+), so "500g"/"100g"/"200g" silently fell through unfixed,
        // causing a JSON parse failure ("Unexpected character ('g'...)") that
        // exhausted all 3 attempts and marked the experiment Invalid even though
        // every other field was perfectly well-formed — seen in experiment #1
        // (Honey Garlic Glazed Salmon, llama3.2:3b).
        s = s.replaceAll(":\\s*(\\d+\\.?\\d*)\\s*[a-zA-Z]+\\s*([,}\\]])", ": $1$2");
        s = s.replaceAll(":\\s*(\\d+)-(\\d+)\\s*([,}\\]])", ": $1$3");
        // Unevaluated arithmetic the model forgot to compute, e.g. "295.5 / servings_estimated"
        // or "12 / 2". For a literal number / literal number, we CAN recover the model's
        // intended value, so we actually compute the division rather than discarding the
        // denominator (previous behaviour silently inflated values, e.g. "295.5 / 4" used
        // to become "295.5" — a 4x overestimate of what the model clearly meant).
        // For number / variable-name we genuinely can't resolve the variable from a flat
        // string regex (its value lives elsewhere in the JSON tree), so the numerator
        // remains the best-available fallback there — that limitation is unavoidable,
        // not an oversight.
        // NOTE: this used to also have an earlier, unscoped "\\b(\\d+)/(\\d+)\\b" -> "0"
        // pass with no colon/quote awareness at all, which zeroed out legitimate quoted
        // fraction quantities like "quantity_value": "1/2" (a normal way to write 1/2 cup)
        // even though that's already valid JSON needing no repair. Removed — the
        // colon-anchored pattern below only touches genuinely unquoted, otherwise-
        // unparseable bare numbers, so quoted fractions are never touched at all.
        s = s.replaceAll(":\\s*(\\d+\\.?\\d*)\\s*/\\s*[a-zA-Z_][a-zA-Z0-9_]*\\s*([,}\\]])", ": $1$2");
        {
            Pattern bareDivision = Pattern.compile(":\\s*(\\d+\\.?\\d*)\\s*/\\s*(\\d+\\.?\\d*)\\s*([,}\\]])");
            Matcher m = bareDivision.matcher(s);
            s = m.replaceAll(mr -> {
                try {
                    double numerator   = Double.parseDouble(mr.group(1));
                    double denominator = Double.parseDouble(mr.group(2));
                    double quotient    = denominator != 0 ? numerator / denominator : 0;
                    return ": " + quotient + mr.group(3);
                } catch (NumberFormatException ex) {
                    return ": 0" + mr.group(3);
                }
            });
        }
        s = s.replaceAll(":\\s*([a-zA-Z][a-zA-Z0-9 _]*)\\s*([,}\\]])", ": \"$1\"$2");
        s = s.replaceAll("\\\\([^\"\\\\bfnrtu/])", " ");
        s = s.replaceAll(",\\s*([}\\]])", "$1");
        s = s.replaceAll("<[^>]+>", "");
        String trimmed = s.trim();
        if (trimmed.startsWith("[")) {
            s = "{\"recipe_name\":\"\",\"servings_estimated\":1,\"amount_per_serving\":{}," +
                "\"ingredients\":" + trimmed + "}";
            trimmed = s.trim();
        }
        // Handle a bare single ingredient object with no envelope at all
        // (e.g. model emits only { "ingredient_name_original": ..., ... }
        // instead of the full { recipe_name, ingredients: [...] } wrapper).
        // Detected by the presence of an ingredient-only key with no top-level
        // "ingredients" or "recipe_name" key.
        if (trimmed.startsWith("{") && !trimmed.contains("\"ingredients\"")
                && (trimmed.contains("\"ingredient_name_original\"") || trimmed.contains("\"ingredient_name_en\""))) {
            s = "{\"recipe_name\":\"\",\"servings_estimated\":1,\"amount_per_serving\":{}," +
                "\"ingredients\":[" + trimmed + "]}";
        }
        return extractLargestObject(s);
    }

    private String extractLargestObject(String s) {
        int bestStart = -1, bestEnd = -1, bestLen = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '{') {
                int depth = 0, end = -1;
                for (int j = i; j < s.length(); j++) {
                    char c = s.charAt(j);
                    if (c == '{') depth++;
                    else if (c == '}') { depth--; if (depth == 0) { end = j; break; } }
                }
                if (end != -1 && (end - i) > bestLen) {
                    bestStart = i; bestEnd = end; bestLen = end - i;
                }
            }
        }
        if (bestStart == -1) return "{}";
        return s.substring(bestStart, bestEnd + 1).trim();
    }

    private String attemptTruncationRecovery(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            int braces = 0, brackets = 0;
            boolean inString = false;
            char prev = 0;
            for (char c : s.toCharArray()) {
                if (c == '"' && prev != '\\') inString = !inString;
                if (!inString) {
                    if      (c == '{') braces++;
                    else if (c == '}') braces--;
                    else if (c == '[') brackets++;
                    else if (c == ']') brackets--;
                }
                prev = c;
            }
            if (braces <= 0 && brackets <= 0) return null;
            StringBuilder sb = new StringBuilder(s.trim());
            if (inString) sb.append("\"");
            String t = sb.toString().stripTrailing();
            if (t.endsWith(",")) sb.deleteCharAt(sb.lastIndexOf(","));
            while (brackets > 0) { sb.append("]"); brackets--; }
            while (braces   > 0) { sb.append("}"); braces--; }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}