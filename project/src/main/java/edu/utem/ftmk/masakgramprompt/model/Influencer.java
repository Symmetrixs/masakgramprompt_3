package edu.utem.ftmk.masakgramprompt.model;

import java.sql.Timestamp;

/**
 * Influencer — maps to the influencer table.
 * Stores the single Malaysian gastronomy influencer selected by the group.
 * This table always contains exactly one record.
 */
public class Influencer {

    private int influencerId;
    private String name;
    private String instagramAccount;
    private String instagramUrl;
    private Timestamp createdAt;

    public int getInfluencerId()            { return influencerId; }
    public void setInfluencerId(int v)      { this.influencerId = v; }

    public String getName()                 { return name; }
    public void setName(String v)           { this.name = v; }

    public String getInstagramAccount()     { return instagramAccount; }
    public void setInstagramAccount(String v){ this.instagramAccount = v; }

    public String getInstagramUrl()         { return instagramUrl; }
    public void setInstagramUrl(String v)   { this.instagramUrl = v; }

    public Timestamp getCreatedAt()         { return createdAt; }
    public void setCreatedAt(Timestamp v)   { this.createdAt = v; }
}
