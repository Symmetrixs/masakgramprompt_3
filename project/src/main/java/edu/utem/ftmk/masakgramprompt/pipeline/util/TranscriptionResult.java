package edu.utem.ftmk.masakgramprompt.pipeline.util;

/**
 * TranscriptionResult
 *
 * Carries the output of a single transcription run including the text,
 * source URLs, and the model/language used.
 *
 * Package : edu.utem.ftmk.masakgramprompt.pipeline.util
 * Based on Week 4 TranscriptionResult — package renamed only.
 */
public class TranscriptionResult {

    public enum Status { SUCCESS, EMPTY, FAILED }

    private final String transcribedText;
    private final String instagramUrl;
    private final String streamUrl;
    private final String whisperModel;
    private final String language;
    private final Status status;

    public TranscriptionResult(String transcribedText, String instagramUrl,
                               String streamUrl, String whisperModel, String language) {
        this.transcribedText = transcribedText != null ? transcribedText : "";
        this.instagramUrl    = instagramUrl;
        this.streamUrl       = streamUrl;
        this.whisperModel    = whisperModel;
        this.language        = language;
        this.status = this.transcribedText.isBlank() ? Status.EMPTY : Status.SUCCESS;
    }

    public String getTranscribedText() { return transcribedText; }
    public String getInstagramUrl()    { return instagramUrl; }
    public String getStreamUrl()       { return streamUrl; }
    public String getWhisperModel()    { return whisperModel; }
    public String getLanguage()        { return language; }
    public Status getStatus()          { return status; }
}
