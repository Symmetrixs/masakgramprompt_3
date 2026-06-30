package edu.utem.ftmk.masakgramprompt.repository;

import edu.utem.ftmk.masakgramprompt.model.Experiment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

@Repository
public class ExperimentRepository {

    private final JdbcTemplate jdbc;

    public ExperimentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public JdbcTemplate getJdbc() {
        return jdbc;
    }

    // Full row mapper — used by findById
    private RowMapper<Experiment> rowMapper() {
        return (rs, rowNum) -> {
            Experiment e = new Experiment();
            e.setExperimentId(rs.getInt("experiment_id"));
            e.setTranscriptId(rs.getInt("transcript_id"));
            e.setModelId(rs.getInt("model_id"));
            e.setTechniqueId(rs.getInt("technique_id"));
            e.setRagEnabled(rs.getBoolean("rag_enabled"));
            e.setStatus(rs.getString("status"));
            e.setExecutedAt(rs.getTimestamp("executed_at"));
            return e;
        };
    }

    // Row mapper with JOIN names for status grid
    private RowMapper<Experiment> rowMapperWithNames() {
        return (rs, rowNum) -> {
            Experiment e = new Experiment();
            e.setExperimentId(rs.getInt("experiment_id"));
            e.setTranscriptId(rs.getInt("transcript_id"));
            e.setModelId(rs.getInt("model_id"));
            e.setTechniqueId(rs.getInt("technique_id"));
            e.setRagEnabled(rs.getBoolean("rag_enabled"));
            e.setStatus(rs.getString("status"));
            e.setExecutedAt(rs.getTimestamp("executed_at"));
            e.setModelName(rs.getString("model_name"));
            e.setTechniqueName(rs.getString("technique_name"));
            return e;
        };
    }

    /**
     * Returns true if an experiment for this transcript+model+technique+rag
     * combination already exists. RAG and non-RAG are separate experiments.
     */
    public boolean existsFor(int transcriptId, int modelId, int techniqueId, boolean ragEnabled) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM experiment " +
            "WHERE transcript_id=? AND model_id=? AND technique_id=? AND rag_enabled=?",
            Integer.class, transcriptId, modelId, techniqueId, ragEnabled);
        return count != null && count > 0;
    }

    /**
     * Legacy overload — defaults ragEnabled=false for backward compatibility
     * with rerun endpoint which doesn't change the rag flag.
     */
    public boolean existsFor(int transcriptId, int modelId, int techniqueId) {
        return existsFor(transcriptId, modelId, techniqueId, false);
    }

    /**
     * Inserts a new experiment row with the given rag_enabled value.
     */
    public int insert(int transcriptId, int modelId, int techniqueId, boolean ragEnabled) {
        String sql = "INSERT INTO experiment (transcript_id, model_id, technique_id, rag_enabled, status) " +
                     "VALUES (?, ?, ?, ?, 'pending')";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, transcriptId);
            ps.setInt(2, modelId);
            ps.setInt(3, techniqueId);
            ps.setBoolean(4, ragEnabled);
            return ps;
        }, keyHolder);
        return keyHolder.getKey().intValue();
    }

    /**
     * Legacy insert — defaults ragEnabled=false.
     */
    public int insert(int transcriptId, int modelId, int techniqueId) {
        return insert(transcriptId, modelId, techniqueId, false);
    }

    public void updateStatus(int experimentId, String status) {
        jdbc.update(
            "UPDATE experiment SET status = ?, executed_at = NOW() WHERE experiment_id = ?",
            status, experimentId);
    }

    public List<Experiment> findByTranscriptId(int transcriptId) {
        String sql = "SELECT e.*, m.model_name, pt.technique_name " +
                     "FROM experiment e " +
                     "JOIN llm_model m ON e.model_id = m.model_id " +
                     "JOIN prompt_technique pt ON e.technique_id = pt.technique_id " +
                     "WHERE e.transcript_id = ? " +
                     "ORDER BY e.experiment_id";
        return jdbc.query(sql, rowMapperWithNames(), transcriptId);
    }

    public Experiment findById(int experimentId) {
        return jdbc.queryForObject(
            "SELECT * FROM experiment WHERE experiment_id = ?",
            rowMapper(), experimentId);
    }
}