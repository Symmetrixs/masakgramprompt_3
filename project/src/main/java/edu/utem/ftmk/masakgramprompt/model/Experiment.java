package edu.utem.ftmk.masakgramprompt.model;

import java.sql.Timestamp;

public class Experiment {
    private int experimentId;
    private int transcriptId;
    private int modelId;
    private int techniqueId;
    private boolean ragEnabled;
    private String status;
    private Timestamp executedAt;

    // model and technique names for display
    private String modelName;
    private String techniqueName;

    public int getExperimentId() { return experimentId; }
    public void setExperimentId(int experimentId) { this.experimentId = experimentId; }

    public int getTranscriptId() { return transcriptId; }
    public void setTranscriptId(int transcriptId) { this.transcriptId = transcriptId; }

    public int getModelId() { return modelId; }
    public void setModelId(int modelId) { this.modelId = modelId; }

    public int getTechniqueId() { return techniqueId; }
    public void setTechniqueId(int techniqueId) { this.techniqueId = techniqueId; }

    public boolean isRagEnabled() { return ragEnabled; }
    public void setRagEnabled(boolean ragEnabled) { this.ragEnabled = ragEnabled; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Timestamp getExecutedAt() { return executedAt; }
    public void setExecutedAt(Timestamp executedAt) { this.executedAt = executedAt; }

    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }

    public String getTechniqueName() { return techniqueName; }
    public void setTechniqueName(String techniqueName) { this.techniqueName = techniqueName; }
}