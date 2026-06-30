package edu.utem.ftmk.masakgramprompt.model;

import java.sql.Timestamp;

/**
 * AudioFile — maps to the audio_file table.
 * One record per reel. Stores MP3 file metadata and human verification results.
 */
public class AudioFile {

    private int audioId;
    private int reelId;
    private String fileName;          // e.g. DV7uZzBE47j.mp3
    private String filePath;          // full path on disk
    private Timestamp fileCreatedAt;
    private long fileSizeBytes;
    private String fileFormat;        // mp3
    private Boolean reelAudioConsistent;
    private String verifiedByMatric;
    private String verifiedByName;
    private Timestamp verifiedAt;

    public int getAudioId()                       { return audioId; }
    public void setAudioId(int v)                { this.audioId = v; }

    public int getReelId()                        { return reelId; }
    public void setReelId(int v)                 { this.reelId = v; }

    public String getFileName()                   { return fileName; }
    public void setFileName(String v)            { this.fileName = v; }

    public String getFilePath()                   { return filePath; }
    public void setFilePath(String v)            { this.filePath = v; }

    public Timestamp getFileCreatedAt()           { return fileCreatedAt; }
    public void setFileCreatedAt(Timestamp v)    { this.fileCreatedAt = v; }

    public long getFileSizeBytes()                { return fileSizeBytes; }
    public void setFileSizeBytes(long v)         { this.fileSizeBytes = v; }

    public String getFileFormat()                 { return fileFormat; }
    public void setFileFormat(String v)          { this.fileFormat = v; }

    public Boolean getReelAudioConsistent()       { return reelAudioConsistent; }
    public void setReelAudioConsistent(Boolean v){ this.reelAudioConsistent = v; }

    public String getVerifiedByMatric()           { return verifiedByMatric; }
    public void setVerifiedByMatric(String v)    { this.verifiedByMatric = v; }

    public String getVerifiedByName()             { return verifiedByName; }
    public void setVerifiedByName(String v)      { this.verifiedByName = v; }

    public Timestamp getVerifiedAt()              { return verifiedAt; }
    public void setVerifiedAt(Timestamp v)       { this.verifiedAt = v; }
}
