package edu.utem.ftmk.masakgramprompt.model;

import java.util.List;

public class ExperimentRequest {
    private int transcriptId;
    private int modelId;
    private List<Integer> techniqueIds;
    private boolean ragEnabled;  // Phase 2: true = inject ground truth as RAG context

    public int getTranscriptId() { return transcriptId; }
    public void setTranscriptId(int transcriptId) { this.transcriptId = transcriptId; }

    public int getModelId() { return modelId; }
    public void setModelId(int modelId) { this.modelId = modelId; }

    public List<Integer> getTechniqueIds() { return techniqueIds; }
    public void setTechniqueIds(List<Integer> techniqueIds) { this.techniqueIds = techniqueIds; }

    public boolean isRagEnabled() { return ragEnabled; }
    public void setRagEnabled(boolean ragEnabled) { this.ragEnabled = ragEnabled; }
}