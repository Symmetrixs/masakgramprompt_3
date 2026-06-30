package edu.utem.ftmk.masakgramprompt.pipeline.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * TranscriberConfig
 *
 * Centralises all configurable settings for the transcription pipeline.
 * Values are injected from application.properties via @Value so the
 * pipeline settings can be changed without recompiling.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.config
 * Based on Week 4 TranscriberConfig — adapted for Spring Boot.
 */
@Component
public class TranscriberConfig {

    @Value("${transcriber.python-executable:}")
    private String pythonExecutable;

    @Value("${transcriber.whisper-model:medium}")
    private String whisperModel;

    @Value("${transcriber.language:ms}")
    private String language;

    @Value("${transcriber.device:cpu}")
    private String device;

    @Value("${transcriber.compute-type:int8}")
    private String computeType;

    @Value("${transcriber.audio-output-dir:audio}")
    private String audioOutputDir;

    @Value("${transcriber.transcript-output-dir:transcript}")
    private String transcriptOutputDir;

    @Value("${transcriber.ytdlp-timeout-seconds:60}")
    private int ytDlpTimeoutSeconds;

    @Value("${transcriber.whisper-timeout-seconds:1800}")
    private int whisperTimeoutSeconds;

    // Getters
    public String getPythonExecutable()      { return pythonExecutable; }
    public String getWhisperModel()          { return whisperModel; }
    public String getLanguage()              { return language; }
    public String getDevice()                { return device; }
    public String getComputeType()           { return computeType; }
    public String getAudioOutputDir()        { return audioOutputDir; }
    public String getTranscriptOutputDir()   { return transcriptOutputDir; }
    public int    getYtDlpTimeoutSeconds()   { return ytDlpTimeoutSeconds; }
    public int    getWhisperTimeoutSeconds() { return whisperTimeoutSeconds; }

    // Setters (kept for programmatic override in tests)
    public TranscriberConfig setPythonExecutable(String v)    { this.pythonExecutable = v; return this; }
    public TranscriberConfig setWhisperModel(String v)        { this.whisperModel = v; return this; }
    public TranscriberConfig setLanguage(String v)            { this.language = v; return this; }
    public TranscriberConfig setDevice(String v)              { this.device = v; return this; }
    public TranscriberConfig setComputeType(String v)         { this.computeType = v; return this; }
    public TranscriberConfig setAudioOutputDir(String v)      { this.audioOutputDir = v; return this; }
    public TranscriberConfig setTranscriptOutputDir(String v) { this.transcriptOutputDir = v; return this; }
    public TranscriberConfig setYtDlpTimeoutSeconds(int v)    { this.ytDlpTimeoutSeconds = v; return this; }
    public TranscriberConfig setWhisperTimeoutSeconds(int v)  { this.whisperTimeoutSeconds = v; return this; }

    @Override
    public String toString() {
        return "TranscriberConfig{whisperModel='" + whisperModel + "', language='" + language +
               "', device='" + device + "', computeType='" + computeType + "'}";
    }
}
