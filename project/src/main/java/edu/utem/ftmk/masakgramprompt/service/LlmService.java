package edu.utem.ftmk.masakgramprompt.service;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.data.message.ChatMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * LlmService
 *
 * Wraps Ollama via LangChain4j and sends prompts to any of the 5 LLMs.
 *
 * Key fix from original: numCtx raised from 4096 to 8192 to prevent
 * the LLM from generating a truncated JSON response mid-ingredient.
 * The original truncation caused JSON parse failures on experiments 1, 3, 4, 5
 * (seen in the Spring Boot log as "Unexpected character" parse errors).
 *
 * Package : edu.utem.ftmk.masakgramprompt.service
 */
@Service
public class LlmService {

    // Model tag constants — match seed_data.sql exactly
    public static final String LLAMA    = "llama3.2:3b";
    public static final String PHI      = "phi4-mini";
    public static final String QWEN     = "qwen2.5:3b";
    public static final String SEALION  = "aisingapore/Gemma-SEA-LION-v4-4B-VL";
    public static final String MEDGEMMA = "medgemma:4b";

    @Value("${ollama.base-url}")
    private String baseUrl;

    @Value("${ollama.timeout-minutes}")
    private int timeoutMinutes;

    /**
     * Builds a ChatModel for the given Ollama model tag.
     *
     * numCtx = 8192: gives the model enough TOTAL context window (input
     * prompt + output response combined) to complete a full JSON response
     * for a recipe with 10-15 ingredients (typically ~4000-6000 tokens).
     * The original 4096 was too small and caused mid-response truncation.
     *
     * numPredict = 4096: this is a SEPARATE setting from numCtx - it caps
     * how many tokens the model is allowed to GENERATE per response,
     * independent of how much context window room is left. This was
     * never explicitly set before, so Ollama was silently applying its
     * own default output cap regardless of numCtx - which is why
     * truncation could still happen even on responses well under the
     * 8192 context ceiling (e.g. experiment #151: ~4,400 characters of
     * output, RAG disabled, nowhere near 8192 tokens total, yet still
     * cut off mid-ingredient). Setting numPredict explicitly closes that
     * gap rather than just raising the unrelated numCtx ceiling again.
     *
     * temperature = 0.1: low randomness for consistent JSON output.
     */
    private ChatModel buildModel(String modelTag) {
        return OllamaChatModel.builder()
                .baseUrl(baseUrl)
                .modelName(modelTag)
                .timeout(Duration.ofMinutes(timeoutMinutes))
                .numCtx(8192)
                .numPredict(4096)
                .temperature(0.1)
                .build();
    }

    /**
     * Sends a system + user prompt to the specified model and returns the response text.
     *
     * @param modelTag     Ollama model tag (use constants above)
     * @param systemPrompt role and instructions
     * @param userPrompt   transcript + JSON scaffold
     * @return raw response string (may still need cleanJson processing)
     */
    public String chat(String modelTag, String systemPrompt, String userPrompt) {
        ChatModel model = buildModel(modelTag);
        List<ChatMessage> messages = List.of(
                SystemMessage.from(systemPrompt),
                UserMessage.from(userPrompt)
        );
        return model.chat(messages).aiMessage().text();
    }
}