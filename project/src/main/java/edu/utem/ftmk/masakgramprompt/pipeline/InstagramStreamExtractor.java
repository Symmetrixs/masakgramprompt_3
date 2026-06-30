package edu.utem.ftmk.masakgramprompt.pipeline;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import edu.utem.ftmk.masakgramprompt.pipeline.config.TranscriberConfig;
import edu.utem.ftmk.masakgramprompt.pipeline.env.EnvironmentResolver;
import edu.utem.ftmk.masakgramprompt.pipeline.exception.TranscriberException;
import edu.utem.ftmk.masakgramprompt.pipeline.process.ProcessResult;
import edu.utem.ftmk.masakgramprompt.pipeline.process.ProcessRunner;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.List;

/**
 * InstagramStreamExtractor
 *
 * Uses yt-dlp --dump-json to extract a direct CDN stream URL from
 * an Instagram Reel URL without downloading the video to disk.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline
 * Based on Week 4 InstagramStreamExtractor — package renamed only.
 */
public class InstagramStreamExtractor {

    private static final Logger log = LoggerFactory.getLogger(InstagramStreamExtractor.class);

    private final ProcessRunner       runner;
    private final EnvironmentResolver envResolver;
    private final TranscriberConfig   config;

    public InstagramStreamExtractor(ProcessRunner runner,
                                    EnvironmentResolver envResolver,
                                    TranscriberConfig config) {
        this.runner      = runner;
        this.envResolver = envResolver;
        this.config      = config;
    }

    public String extract(String instagramUrl) throws TranscriberException {
        validateInput(instagramUrl);

        String ytDlpPath = envResolver.resolveYtDlp();
        log.info("Extracting stream URL from: {}", instagramUrl);

        List<String> command = Arrays.asList(
            ytDlpPath, "--dump-json", "--no-playlist", instagramUrl);

        ProcessResult result = runner.run(config.getYtDlpTimeoutSeconds(), command);

        if (!result.isSuccess()) {
            throw new TranscriberException(buildYtDlpErrorMessage(result, instagramUrl));
        }

        String json = result.getStdout().trim();
        if (StringUtils.isBlank(json)) {
            throw new TranscriberException(
                "yt-dlp produced no output for URL: " + instagramUrl +
                ". The post may be private or the URL may be invalid.");
        }

        return parseStreamUrl(json, instagramUrl);
    }

    private void validateInput(String url) throws TranscriberException {
        if (StringUtils.isBlank(url))
            throw new TranscriberException("Instagram URL must not be blank.");
        if (!url.toLowerCase().contains("instagram.com"))
            throw new TranscriberException("URL does not appear to be an Instagram URL: " + url);
    }

    private String parseStreamUrl(String json, String instagramUrl) throws TranscriberException {
        JsonObject root;
        try {
            root = JsonParser.parseString(json).getAsJsonObject();
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new TranscriberException(
                "Failed to parse yt-dlp JSON for: " + instagramUrl + " — " + e.getMessage(), e);
        }

        // Priority 1: top-level "url"
        if (root.has("url") && !root.get("url").isJsonNull()) {
            String url = root.get("url").getAsString().trim();
            if (!url.isBlank()) return url;
        }

        // Priority 2: last entry in "formats" array (best quality last)
        if (root.has("formats") && root.get("formats").isJsonArray()) {
            var formats = root.getAsJsonArray("formats");
            for (int i = formats.size() - 1; i >= 0; i--) {
                var format = formats.get(i).getAsJsonObject();
                if (format.has("url") && !format.get("url").isJsonNull()) {
                    String url = format.get("url").getAsString().trim();
                    if (!url.isBlank() && url.startsWith("http")) return url;
                }
            }
        }

        // Priority 3: manifest_url
        if (root.has("manifest_url") && !root.get("manifest_url").isJsonNull()) {
            String url = root.get("manifest_url").getAsString().trim();
            if (!url.isBlank()) return url;
        }

        throw new TranscriberException(
            "Could not find any stream URL in yt-dlp output for: " + instagramUrl);
    }

    private String buildYtDlpErrorMessage(ProcessResult result, String url) {
        String stderr = result.getStderr().toLowerCase();
        String base   = "yt-dlp failed (exit " + result.getExitCode() + ") for: " + url;
        if (stderr.contains("private") || stderr.contains("login required"))
            return base + "\nThe post is private or requires login.";
        if (stderr.contains("not found") || stderr.contains("404"))
            return base + "\nPost not found — may have been deleted.";
        if (stderr.contains("network") || stderr.contains("connection"))
            return base + "\nNetwork error. Check your internet connection.";
        return base + (result.getStderr().isBlank() ? "" : "\n" + result.getStderr().trim());
    }
}
