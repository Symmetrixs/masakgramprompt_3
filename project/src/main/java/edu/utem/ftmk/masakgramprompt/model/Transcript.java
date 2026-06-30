package edu.utem.ftmk.masakgramprompt.model;

import java.sql.Timestamp;

/**
 * Transcript — maps to the transcript table.
 * One record per reel/audio. Stores Faster-Whisper output metadata
 * and human verification results.
 */
public class Transcript {

    private int transcriptId;
    private int reelId;
    private int audioId;
    private String fileName;           // e.g. 01_JAYKESAV_MENON.txt
    private String filePath;           // full path on disk
    private Timestamp fileCreatedAt;
    private long fileSizeBytes;
    private String fileFormat;         // txt
    private Boolean audioTranscriptConsistent;
    private String verifiedByMatric;
    private String verifiedByName;
    private Timestamp verifiedAt;

    // Joined display fields
    private String reelUrl;
    private String identifiedByName;
    private String languageTag;

    public int getTranscriptId()                      { return transcriptId; }
    public void setTranscriptId(int v)               { this.transcriptId = v; }

    public int getReelId()                            { return reelId; }
    public void setReelId(int v)                     { this.reelId = v; }

    public int getAudioId()                           { return audioId; }
    public void setAudioId(int v)                    { this.audioId = v; }

    public String getFileName()                       { return fileName; }
    public void setFileName(String v)                { this.fileName = v; }

    public String getFilePath()                       { return filePath; }
    public void setFilePath(String v)                { this.filePath = v; }

    public Timestamp getFileCreatedAt()               { return fileCreatedAt; }
    public void setFileCreatedAt(Timestamp v)        { this.fileCreatedAt = v; }

    public long getFileSizeBytes()                    { return fileSizeBytes; }
    public void setFileSizeBytes(long v)             { this.fileSizeBytes = v; }

    public String getFileFormat()                     { return fileFormat; }
    public void setFileFormat(String v)              { this.fileFormat = v; }

    public Boolean getAudioTranscriptConsistent()     { return audioTranscriptConsistent; }
    public void setAudioTranscriptConsistent(Boolean v){ this.audioTranscriptConsistent = v; }

    public String getVerifiedByMatric()               { return verifiedByMatric; }
    public void setVerifiedByMatric(String v)        { this.verifiedByMatric = v; }

    public String getVerifiedByName()                 { return verifiedByName; }
    public void setVerifiedByName(String v)          { this.verifiedByName = v; }

    public Timestamp getVerifiedAt()                  { return verifiedAt; }
    public void setVerifiedAt(Timestamp v)           { this.verifiedAt = v; }

    public String getReelUrl()                        { return reelUrl; }
    public void setReelUrl(String v)                 { this.reelUrl = v; }

    public String getIdentifiedByName()               { return identifiedByName; }
    public void setIdentifiedByName(String v)        { this.identifiedByName = v; }

    public String getLanguageTag()                    { return languageTag; }
    public void setLanguageTag(String v)             { this.languageTag = v; }
}
