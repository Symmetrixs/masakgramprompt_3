package edu.utem.ftmk.masakgramprompt.model;

import java.sql.Date;
import java.sql.Timestamp;

/**
 * Reel — maps to the reel table.
 * Each row represents one Instagram Reel URL identified by a team member.
 * Between 40 and 50 records total depending on group size.
 */
public class Reel {

    private int reelId;
    private int influencerId;
    private String reelIdInstagram;   // e.g. DV7uZzBE47j
    private String reelUrl;           // full Instagram URL
    private String identifiedByMatric;
    private String identifiedByName;
    private Date identifiedDate;
    private Timestamp createdAt;

    // Joined fields (not in DB — populated for display)
    private String influencerName;
    private String transcriptStatus;  // "transcribed" | "pending"
    private String audioStatus;       // "downloaded" | "pending"

    public int getReelId()                      { return reelId; }
    public void setReelId(int v)               { this.reelId = v; }

    public int getInfluencerId()               { return influencerId; }
    public void setInfluencerId(int v)         { this.influencerId = v; }

    public String getReelIdInstagram()         { return reelIdInstagram; }
    public void setReelIdInstagram(String v)   { this.reelIdInstagram = v; }

    public String getReelUrl()                 { return reelUrl; }
    public void setReelUrl(String v)           { this.reelUrl = v; }

    public String getIdentifiedByMatric()      { return identifiedByMatric; }
    public void setIdentifiedByMatric(String v){ this.identifiedByMatric = v; }

    public String getIdentifiedByName()        { return identifiedByName; }
    public void setIdentifiedByName(String v)  { this.identifiedByName = v; }

    public Date getIdentifiedDate()            { return identifiedDate; }
    public void setIdentifiedDate(Date v)      { this.identifiedDate = v; }

    public Timestamp getCreatedAt()            { return createdAt; }
    public void setCreatedAt(Timestamp v)      { this.createdAt = v; }

    public String getInfluencerName()          { return influencerName; }
    public void setInfluencerName(String v)    { this.influencerName = v; }

    public String getTranscriptStatus()        { return transcriptStatus; }
    public void setTranscriptStatus(String v)  { this.transcriptStatus = v; }

    public String getAudioStatus()             { return audioStatus; }
    public void setAudioStatus(String v)       { this.audioStatus = v; }
}
