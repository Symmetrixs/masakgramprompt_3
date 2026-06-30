package edu.utem.ftmk.masakgramprompt.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * PromptService
 *
 * Loads prompt text files from disk and fills in the {{TRANSCRIPT}} placeholder.
 *
 * Fix from original: path resolution now tries multiple strategies so that
 * the service works whether you run from Eclipse (working dir = project root)
 * or from a JAR (classpath fallback).
 *
 * Package : edu.utem.ftmk.masakgramprompt.service
 */
@Service
public class PromptService {

    private static final Logger log = LoggerFactory.getLogger(PromptService.class);

    /**
     * Loads a prompt file and replaces {{TRANSCRIPT}} with the transcript text.
     * Used for user prompts which contain the transcript placeholder.
     *
     * @param filePath relative path stored in prompt_technique.user_prompt_file
     * @param transcript the transcript text to inject
     * @return filled prompt string
     */
    public String loadAndFill(String filePath, String transcript) throws IOException {
        String content = loadFile(filePath);
        return content.replace("{{TRANSCRIPT}}", transcript);
    }

    /**
     * Loads a prompt file as-is.
     * Used for system prompts which have no placeholder.
     *
     * @param filePath relative path stored in prompt_technique.system_prompt_file
     * @return prompt string
     */
    public String load(String filePath) throws IOException {
        return loadFile(filePath);
    }

    /**
     * Resolves and reads a prompt file using three strategies in order:
     *
     *   1. Absolute path — use as-is if the file exists.
     *   2. Relative path from user.dir (Eclipse project root).
     *      e.g. "prompts/zero_shot_system.txt" → "<project>/prompts/zero_shot_system.txt"
     *   3. Classpath resource fallback (for JAR deployment).
     *
     * This ensures the prompts folder works regardless of how the application is started.
     */
    private String loadFile(String filePath) throws IOException {
        // Strategy 1: absolute path
        Path absolute = Paths.get(filePath);
        if (absolute.isAbsolute() && Files.exists(absolute)) {
            log.debug("Loading prompt from absolute path: {}", filePath);
            return Files.readString(absolute, StandardCharsets.UTF_8);
        }

        // Strategy 2: relative to project root (user.dir)
        Path fromRoot = Paths.get(System.getProperty("user.dir"), filePath);
        if (Files.exists(fromRoot)) {
            log.debug("Loading prompt from project root: {}", fromRoot);
            return Files.readString(fromRoot, StandardCharsets.UTF_8);
        }

        // Strategy 3: classpath resource
        String classpathPath = filePath.startsWith("/") ? filePath : "/" + filePath;
        try (InputStream is = PromptService.class.getResourceAsStream(classpathPath)) {
            if (is != null) {
                log.debug("Loading prompt from classpath: {}", classpathPath);
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        throw new IOException(
            "Prompt file not found: '" + filePath + "'\n" +
            "  Tried absolute: " + absolute + "\n" +
            "  Tried project root: " + fromRoot + "\n" +
            "  Tried classpath: " + classpathPath + "\n" +
            "  Make sure the 'prompts' folder is in your project root " +
            "  (same level as 'src') and contains all 8 prompt files.");
    }
}
